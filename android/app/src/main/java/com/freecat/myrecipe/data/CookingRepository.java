package com.freecat.myrecipe.data;

import android.content.Context;

import com.freecat.myrecipe.db.AppDatabase;
import com.freecat.myrecipe.db.entity.ActiveTimer;
import com.freecat.myrecipe.db.entity.CookingSession;
import com.freecat.myrecipe.db.entity.Recipe;
import com.freecat.myrecipe.timer.RecipeTimerManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class CookingRepository {
    private static final Type LONG_LIST_TYPE = new TypeToken<List<Long>>() { }.getType();
    private final AppDatabase database;
    private final RecipeRepository recipeRepository;
    private final RecipeTimerManager timerManager;
    private final Gson gson;

    public CookingRepository(Context context, RecipeRepository recipeRepository, RecipeTimerManager timerManager) {
        database = AppDatabase.getInstance(context);
        this.recipeRepository = recipeRepository;
        this.timerManager = timerManager;
        gson = new Gson();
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
        state.activeTimer = database.activeTimerDao().findTimer();
        state.remainingMillis = timerManager.getRemainingMillis(state.activeTimer);
        state.permissions = timerManager.getPermissionState();
        return state;
    }

    public CookingState startCooking(long recipeId, boolean replaceExisting) {
        CookingSession activeSession = database.cookingSessionDao().findActiveSession();
        if (activeSession != null && activeSession.recipeId != recipeId) {
            if (!replaceExisting) {
                Recipe currentRecipe = database.recipeDao().findById(activeSession.recipeId);
                String title = currentRecipe == null ? "当前菜谱" : currentRecipe.title;
                throw new IllegalStateException("当前正在制作《" + title + "》，请确认切换");
            }
            finishCooking();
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
        CookingSession session = requiredSession();
        session.checkedIngredientIdsJson = gson.toJson(checkedIngredientIds == null ? new ArrayList<Long>() : checkedIngredientIds);
        session.completedStepIdsJson = gson.toJson(completedStepIds == null ? new ArrayList<Long>() : completedStepIds);
        database.cookingSessionDao().upsert(session);
        return getCookingState();
    }

    public void finishCooking() {
        timerManager.cancelTimer();
        database.cookingSessionDao().clearSession();
    }

    public CookingState startTimer(TimerStartRequest request) {
        CookingSession session = requiredSession();
        if (request == null || request.recipeId != session.recipeId) {
            throw new IllegalArgumentException("计时菜谱无效");
        }
        timerManager.startTimer(request.recipeId, request.stepId, request.label, request.durationSeconds);
        return getCookingState();
    }

    public CookingState startStandaloneTimer(long durationSeconds, String label) {
        timerManager.startTimer(0L, null,
                label == null || label.trim().length() == 0 ? "做菜倒计时" : label.trim(),
                durationSeconds);
        return getCookingState();
    }

    public CookingState pauseTimer() {
        timerManager.pauseTimer();
        return getCookingState();
    }

    public CookingState resumeTimer() {
        timerManager.resumeTimer();
        return getCookingState();
    }

    public CookingState cancelTimer() {
        timerManager.cancelTimer();
        return getCookingState();
    }

    private CookingSession requiredSession() {
        CookingSession session = database.cookingSessionDao().findActiveSession();
        if (session == null) {
            throw new IllegalStateException("当前没有进行中的制作");
        }
        return session;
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
        public ActiveTimer activeTimer;
        public long remainingMillis;
        public RecipeTimerManager.TimerPermissionState permissions;
    }

    public static class TimerStartRequest {
        public long recipeId;
        public Long stepId;
        public String label;
        public long durationSeconds;
    }
}
