package com.freecat.myrecipe.data;

import android.content.Context;

import com.freecat.myrecipe.db.AppDatabase;
import com.freecat.myrecipe.db.entity.ActiveTimer;
import com.freecat.myrecipe.db.entity.CookingSession;
import com.freecat.myrecipe.db.entity.CookingLog;
import com.freecat.myrecipe.db.entity.Recipe;
import com.freecat.myrecipe.license.LicenseManager;
import com.freecat.myrecipe.timer.RecipeTimerManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.Comparator;

public class CookingRepository {
    private static final Type LONG_LIST_TYPE = new TypeToken<List<Long>>() { }.getType();
    private final AppDatabase database;
    private final RecipeRepository recipeRepository;
    private final RecipeTimerManager timerManager;
    private final Gson gson;
    private final LicenseManager licenseManager;

    public CookingRepository(Context context, RecipeRepository recipeRepository, RecipeTimerManager timerManager) {
        database = AppDatabase.getInstance(context);
        this.recipeRepository = recipeRepository;
        this.timerManager = timerManager;
        gson = new Gson();
        licenseManager = new LicenseManager(context);
    }

    public CookingState getCookingState() {
        CookingState state = new CookingState();
        state.session = database.cookingSessionDao().findActiveSession();
        if (state.session != null) {
            state.recipeDetail = recipeRepository.getRecipeDetail(state.session.recipeId);
            state.checkedIngredientIds = parseIds(state.session.checkedIngredientIdsJson);
            state.completedStepIds = parseIds(state.session.completedStepIdsJson);
        } else {
            state.checkedIngredientIds = new ArrayList<>();
            state.completedStepIds = new ArrayList<>();
        }
        List<ActiveTimer> rawTimers = timerManager.listTimers();
        ActiveTimer primaryTimer = null;
        for (ActiveTimer timer : rawTimers) {
            TimerItem item = new TimerItem();
            item.id = timer.id;
            item.recipeId = timer.recipeId;
            item.stepId = timer.stepId;
            item.label = timer.label;
            item.durationSeconds = timer.durationSeconds;
            item.endsAt = timer.endsAt;
            item.remainingWhenPaused = timer.remainingWhenPaused;
            item.status = timer.status;
            item.remainingMillis = timerManager.getRemainingMillis(timer);
            state.timers.add(item);
            if (primaryTimer == null) {
                primaryTimer = timer;
            } else if ("completed".equals(timer.status) && !"completed".equals(primaryTimer.status)) {
                primaryTimer = timer;
            } else if ("running".equals(timer.status)
                    && !"completed".equals(primaryTimer.status)
                    && (!"running".equals(primaryTimer.status) || timer.endsAt < primaryTimer.endsAt)) {
                primaryTimer = timer;
            }
        }
        state.activeTimer = primaryTimer;
        state.remainingMillis = timerManager.getRemainingMillis(primaryTimer);
        state.permissions = timerManager.getPermissionState();
        return state;
    }

    public CookingState startCooking(long recipeId, boolean replaceExisting) {
        licenseManager.requireActiveWriteAccess();
        CookingSession activeSession = database.cookingSessionDao().findActiveSession();
        if (activeSession != null && activeSession.recipeId != recipeId) {
            if (!replaceExisting) {
                Recipe currentRecipe = database.recipeDao().findById(activeSession.recipeId);
                String title = currentRecipe == null ? "当前菜谱" : currentRecipe.title;
                throw new IllegalStateException("当前正在制作《" + title + "》，请确认切换");
            }
            finishCooking(false, "");
        }
        if (activeSession == null || activeSession.recipeId != recipeId) {
            Recipe recipe = database.recipeDao().findById(recipeId);
            if (recipe == null) {
                throw new IllegalArgumentException("菜谱不存在");
            }
            CookingSession session = new CookingSession();
            session.id = 1;
            session.recipeId = recipeId;
            session.checkedIngredientIdsJson = "[]";
            session.completedStepIdsJson = "[]";
            session.startedAt = System.currentTimeMillis();
            session.status = "active";
            database.cookingSessionDao().upsert(session);
        }
        return getCookingState();
    }

    public CookingState updateCookingProgress(List<Long> checkedIngredientIds, List<Long> completedStepIds) {
        licenseManager.requireActiveWriteAccess();
        CookingSession session = requiredSession();
        session.checkedIngredientIdsJson = gson.toJson(checkedIngredientIds == null ? new ArrayList<Long>() : checkedIngredientIds);
        session.completedStepIdsJson = gson.toJson(completedStepIds == null ? new ArrayList<Long>() : completedStepIds);
        database.cookingSessionDao().upsert(session);
        return getCookingState();
    }

    public CookingState finishCooking(boolean recordCount, String reviewNote) {
        licenseManager.requireActiveWriteAccess();
        CookingSession session = requiredSession();
        final long recipeId = session.recipeId;
        final String normalizedNote = normalizeReviewNote(reviewNote);
        timerManager.cancelRecipeTimers();
        database.runInTransaction(() -> {
            database.cookingSessionDao().clearSession();
            if (recordCount) {
                recordCook(recipeId, normalizedNote, System.currentTimeMillis());
            }
        });
        return getCookingState();
    }

    public RecipeRepository.RecipeDetail recordManualCook(long recipeId, String reviewNote) {
        licenseManager.requireActiveWriteAccess();
        final String normalizedNote = normalizeReviewNote(reviewNote);
        database.runInTransaction(() -> {
            Recipe recipe = database.recipeDao().findById(recipeId);
            if (recipe == null) throw new IllegalArgumentException("菜谱不存在");
            recordCook(recipeId, normalizedNote, System.currentTimeMillis());
        });
        return recipeRepository.getRecipeDetail(recipeId);
    }

    public List<CookingLog> getRecipeCookingLogs(long recipeId) {
        if (database.recipeDao().findById(recipeId) == null) {
            throw new IllegalArgumentException("菜谱不存在");
        }
        return database.cookingLogDao().listByRecipe(recipeId);
    }

    public CookingStats getCookingStats(long planId) {
        if (database.planDao().findById(planId) == null) {
            throw new IllegalArgumentException("方案不存在");
        }
        CookingStats stats = new CookingStats();
        List<Recipe> recipes = database.recipeDao().listByPlan(planId);
        stats.totalRecipeCount = recipes.size();
        long revisitBefore = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L;
        for (Recipe recipe : recipes) {
            stats.totalCookCount += recipe.cookCount;
            if (recipe.cookCount > 0) stats.cookedRecipeCount++;
            if (recipe.cookCount == 0 || recipe.lastCookedAt == null || recipe.lastCookedAt < revisitBefore) {
                stats.revisitRecipes.add(recipe);
            }
        }
        Collections.sort(recipes, new Comparator<Recipe>() {
            @Override public int compare(Recipe left, Recipe right) {
                if (left.cookCount != right.cookCount) return right.cookCount - left.cookCount;
                long leftTime = left.lastCookedAt == null ? 0L : left.lastCookedAt;
                long rightTime = right.lastCookedAt == null ? 0L : right.lastCookedAt;
                return Long.compare(rightTime, leftTime);
            }
        });
        for (Recipe recipe : recipes) {
            if (recipe.cookCount > 0 && stats.topRecipes.size() < 5) stats.topRecipes.add(recipe);
        }
        stats.recentLogs = database.cookingLogDao().listRecentByPlan(planId, 20);
        return stats;
    }

    public CookingState startTimer(TimerStartRequest request) {
        licenseManager.requireActiveWriteAccess();
        CookingSession session = requiredSession();
        if (request == null || request.recipeId != session.recipeId) {
            throw new IllegalArgumentException("计时菜谱无效");
        }
        timerManager.startTimer(request.recipeId, request.stepId, request.label, request.durationSeconds);
        return getCookingState();
    }

    public CookingState startStandaloneTimer(long durationSeconds, String label) {
        licenseManager.requireActiveWriteAccess();
        timerManager.startTimer(0L, null,
                label == null || label.trim().length() == 0 ? "做菜倒计时" : label.trim(),
                durationSeconds);
        return getCookingState();
    }

    public CookingState pauseTimer() {
        return pauseTimer(0);
    }

    public CookingState pauseTimer(int timerId) {
        timerManager.pauseTimer(timerId);
        return getCookingState();
    }

    public CookingState resumeTimer() {
        return resumeTimer(0);
    }

    public CookingState resumeTimer(int timerId) {
        timerManager.resumeTimer(timerId);
        return getCookingState();
    }

    public CookingState cancelTimer() {
        return cancelTimer(0);
    }

    public CookingState cancelTimer(int timerId) {
        timerManager.cancelTimer(timerId);
        return getCookingState();
    }

    private CookingSession requiredSession() {
        CookingSession session = database.cookingSessionDao().findActiveSession();
        if (session == null) {
            throw new IllegalStateException("当前没有进行中的制作");
        }
        return session;
    }

    private void recordCook(long recipeId, String reviewNote, long cookedAt) {
        database.recipeDao().incrementCookCount(recipeId, cookedAt);
        CookingLog log = new CookingLog();
        log.recipeId = recipeId;
        log.cookedAt = cookedAt;
        log.reviewNote = reviewNote;
        database.cookingLogDao().insert(log);
    }

    private String normalizeReviewNote(String value) {
        String note = value == null ? "" : value.trim();
        if (note.length() > 200) throw new IllegalArgumentException("复盘心得不能超过200字");
        return note;
    }

    private List<Long> parseIds(String value) {
        try {
            List<Long> parsed = gson.fromJson(value == null ? "[]" : value, LONG_LIST_TYPE);
            return parsed == null ? new ArrayList<Long>() : parsed;
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    public static class CookingState {
        public CookingSession session;
        public RecipeRepository.RecipeDetail recipeDetail;
        public List<Long> checkedIngredientIds;
        public List<Long> completedStepIds;
        public List<TimerItem> timers = new ArrayList<>();
        public ActiveTimer activeTimer;
        public long remainingMillis;
        public RecipeTimerManager.TimerPermissionState permissions;
    }

    public static class TimerItem {
        public int id;
        public long recipeId;
        public Long stepId;
        public String label;
        public long durationSeconds;
        public long endsAt;
        public long remainingWhenPaused;
        public String status;
        public long remainingMillis;
    }

    public static class TimerStartRequest {
        public long recipeId;
        public Long stepId;
        public String label;
        public long durationSeconds;
    }

    public static class CookingStats {
        public int totalCookCount;
        public int cookedRecipeCount;
        public int totalRecipeCount;
        public List<Recipe> topRecipes = new ArrayList<>();
        public List<Recipe> revisitRecipes = new ArrayList<>();
        public List<com.freecat.myrecipe.db.dao.CookingLogDao.RecentCookingLog> recentLogs = new ArrayList<>();
    }
}
