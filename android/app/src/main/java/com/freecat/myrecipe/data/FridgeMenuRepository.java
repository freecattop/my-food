package com.freecat.myrecipe.data;

import android.content.Context;

import com.freecat.myrecipe.db.AppDatabase;
import com.freecat.myrecipe.db.entity.Category;
import com.freecat.myrecipe.db.entity.FridgeItem;
import com.freecat.myrecipe.db.entity.Ingredient;
import com.freecat.myrecipe.db.entity.Plan;
import com.freecat.myrecipe.db.entity.Recipe;
import com.freecat.myrecipe.license.LicenseManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class FridgeMenuRepository {
    private static final String FRIDGE = "fridge";
    private static final String FREEZER = "freezer";
    private static final String PANTRY = "pantry";
    private final AppDatabase database;
    private final LicenseManager licenseManager;

    public FridgeMenuRepository(Context context) {
        database = AppDatabase.getInstance(context.getApplicationContext());
        licenseManager = new LicenseManager(context);
    }

    public List<FridgeItem> listFridgeItems(long planId) {
        requiredPlan(planId);
        return database.fridgeItemDao().listByPlan(planId);
    }

    public FridgeItem saveFridgeItem(SaveFridgeItemRequest request) {
        licenseManager.requireActiveWriteAccess();
        if (request == null) {
            throw new IllegalArgumentException("库存数据无效");
        }
        Plan plan = requiredPlan(request.planId);
        String name = normalizeIngredientName(request.name);
        String amount = request.amount == null ? "" : request.amount.trim();
        if (amount.length() > 60) {
            throw new IllegalArgumentException("数量或备注不能超过60字");
        }
        String storageType = normalizeStorageType(request.storageType);
        FridgeItem existingByName = database.fridgeItemDao().findByPlanAndName(plan.id, name);
        if (request.id > 0) {
            FridgeItem item = database.fridgeItemDao().findById(request.id);
            if (item == null || item.planId != plan.id) {
                throw new IllegalArgumentException("库存食材不存在");
            }
            if (existingByName != null && existingByName.id != item.id) {
                existingByName.amount = amount;
                existingByName.storageType = storageType;
                existingByName.updatedAt = System.currentTimeMillis();
                database.fridgeItemDao().update(existingByName);
                database.fridgeItemDao().deleteById(item.id);
                return existingByName;
            }
            item.name = name;
            item.amount = amount;
            item.storageType = storageType;
            item.updatedAt = System.currentTimeMillis();
            database.fridgeItemDao().update(item);
            return item;
        }
        if (existingByName != null) {
            existingByName.amount = amount;
            existingByName.storageType = storageType;
            existingByName.updatedAt = System.currentTimeMillis();
            database.fridgeItemDao().update(existingByName);
            return existingByName;
        }
        FridgeItem item = new FridgeItem();
        item.planId = plan.id;
        item.name = name;
        item.amount = amount;
        item.storageType = storageType;
        item.updatedAt = System.currentTimeMillis();
        item.id = database.fridgeItemDao().insert(item);
        return item;
    }

    public void deleteFridgeItem(long id) {
        licenseManager.requireActiveWriteAccess();
        if (database.fridgeItemDao().findById(id) == null) {
            throw new IllegalArgumentException("库存食材不存在");
        }
        database.fridgeItemDao().deleteById(id);
    }

    public void deleteFridgeItems(List<Long> ids) {
        licenseManager.requireActiveWriteAccess();
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("请选择要删除的食材");
        }
        database.fridgeItemDao().deleteByIds(ids);
    }

    public List<FridgeRecommendation> getFridgeRecommendations(long planId) {
        requiredPlan(planId);
        return buildRecommendations(planId);
    }

    public BlindBoxResult drawBlindBox(long planId, int maxCookTimeMinutes,
                                       boolean preferFridge, long excludeRecipeId) {
        List<FridgeRecommendation> candidates = buildRecommendations(planId);
        List<FridgeRecommendation> filtered = new ArrayList<>();
        for (FridgeRecommendation recommendation : candidates) {
            Integer cookTime = recommendation.recipe.cookTime;
            boolean timeMatches = maxCookTimeMinutes <= 0
                    ? true
                    : cookTime != null && cookTime <= maxCookTimeMinutes;
            if (timeMatches && recommendation.recipe.id != excludeRecipeId) {
                filtered.add(recommendation);
            }
        }
        if (filtered.isEmpty() && excludeRecipeId > 0) {
            for (FridgeRecommendation recommendation : candidates) {
                Integer cookTime = recommendation.recipe.cookTime;
                if (maxCookTimeMinutes <= 0 || (cookTime != null && cookTime <= maxCookTimeMinutes)) {
                    filtered.add(recommendation);
                }
            }
        }
        if (filtered.isEmpty()) {
            throw new IllegalStateException("没有符合条件的菜谱，请放宽制作时间后重试");
        }
        if (preferFridge) {
            sortRecommendations(filtered, true);
            int best = filtered.get(0).matchedCount;
            List<FridgeRecommendation> bestMatches = new ArrayList<>();
            for (FridgeRecommendation item : filtered) {
                if (item.matchedCount == best) {
                    bestMatches.add(item);
                }
            }
            filtered = bestMatches;
        }
        BlindBoxResult result = new BlindBoxResult();
        result.recommendation = filtered.get((int) (System.currentTimeMillis() % filtered.size()));
        return result;
    }

    public BanquetMenu generateBanquetMenu(long planId, int guestCount,
                                           List<String> tasteTags, boolean preferFridge) {
        requiredPlan(planId);
        int targetCount = dishCountForGuests(guestCount);
        List<FridgeRecommendation> candidates = buildRecommendations(planId);
        if (candidates.isEmpty()) {
            throw new IllegalStateException("当前方案还没有菜谱，先添加菜谱再生成菜单");
        }
        final Set<String> selectedTags = tasteTags == null ? new HashSet<String>() : new HashSet<>(tasteTags);
        Collections.sort(candidates, new Comparator<FridgeRecommendation>() {
            @Override
            public int compare(FridgeRecommendation left, FridgeRecommendation right) {
                int score = scoreRecipe(right, selectedTags) - scoreRecipe(left, selectedTags);
                if (score != 0) return score;
                if (preferFridge && left.matchedCount != right.matchedCount) {
                    return right.matchedCount - left.matchedCount;
                }
                return Integer.compare(safeCookTime(left.recipe), safeCookTime(right.recipe));
            }
        });
        List<FridgeRecommendation> selected = selectBalanced(candidates, targetCount);
        BanquetMenu menu = new BanquetMenu();
        menu.guestCount = guestCount;
        menu.recommendedDishCount = targetCount;
        menu.candidates = candidates;
        menu.dishes = selected;
        for (FridgeRecommendation dish : selected) {
            menu.totalCookTime += safeCookTime(dish.recipe);
        }
        menu.ingredients = mergeIngredients(selected, false);
        menu.missingIngredients = mergeIngredients(selected, true);
        return menu;
    }

    private List<FridgeRecommendation> buildRecommendations(long planId) {
        List<FridgeItem> inventory = database.fridgeItemDao().listByPlan(planId);
        List<String> availableNames = new ArrayList<>();
        for (FridgeItem item : inventory) availableNames.add(item.name);
        List<FridgeRecommendation> results = new ArrayList<>();
        for (Recipe recipe : database.recipeDao().listByPlan(planId)) {
            FridgeRecommendation result = new FridgeRecommendation();
            result.recipe = recipe;
            result.menuType = classify(recipe);
            result.ingredients = database.ingredientDao().listByRecipe(recipe.id);
            result.totalCount = result.ingredients.size();
            for (Ingredient ingredient : result.ingredients) {
                if (matchesAny(ingredient.name, availableNames)) result.matchedCount++;
                else result.missingIngredients.add(ingredient);
            }
            result.complete = result.missingIngredients.isEmpty();
            results.add(result);
        }
        sortRecommendations(results, true);
        return results;
    }

    private void sortRecommendations(List<FridgeRecommendation> values, final boolean useCookTime) {
        Collections.sort(values, new Comparator<FridgeRecommendation>() {
            @Override
            public int compare(FridgeRecommendation left, FridgeRecommendation right) {
                int leftPercent = left.totalCount == 0 ? 0 : left.matchedCount * 100 / left.totalCount;
                int rightPercent = right.totalCount == 0 ? 0 : right.matchedCount * 100 / right.totalCount;
                if (leftPercent != rightPercent) return rightPercent - leftPercent;
                if (left.matchedCount != right.matchedCount) return right.matchedCount - left.matchedCount;
                return useCookTime ? Integer.compare(safeCookTime(left.recipe), safeCookTime(right.recipe)) : 0;
            }
        });
    }

    private List<FridgeRecommendation> selectBalanced(List<FridgeRecommendation> candidates, int target) {
        List<FridgeRecommendation> selected = new ArrayList<>();
        String[] types = {"主菜", "素菜", "汤羹", "甜点"};
        for (String type : types) {
            for (FridgeRecommendation candidate : candidates) {
                if (selected.size() >= target) break;
                if (type.equals(candidate.menuType) && !containsRecipe(selected, candidate.recipe.id)) {
                    selected.add(candidate);
                    break;
                }
            }
        }
        for (FridgeRecommendation candidate : candidates) {
            if (selected.size() >= target) break;
            if (!containsRecipe(selected, candidate.recipe.id)) selected.add(candidate);
        }
        return selected;
    }

    private List<IngredientSummary> mergeIngredients(List<FridgeRecommendation> dishes, boolean missingOnly) {
        Map<String, IngredientSummary> merged = new HashMap<>();
        for (FridgeRecommendation dish : dishes) {
            List<Ingredient> source = missingOnly ? dish.missingIngredients : dish.ingredients;
            for (Ingredient ingredient : source) {
                String key = normalizeIngredientName(ingredient.name);
                IngredientSummary summary = merged.get(key);
                if (summary == null) {
                    summary = new IngredientSummary();
                    summary.name = ingredient.name;
                    merged.put(key, summary);
                }
                if (ingredient.amount != null && ingredient.amount.trim().length() > 0
                        && !summary.amounts.contains(ingredient.amount.trim())) {
                    summary.amounts.add(ingredient.amount.trim());
                }
            }
        }
        List<IngredientSummary> values = new ArrayList<>(merged.values());
        for (IngredientSummary value : values) value.amount = join(value.amounts);
        Collections.sort(values, new Comparator<IngredientSummary>() {
            @Override public int compare(IngredientSummary left, IngredientSummary right) {
                return left.name.compareTo(right.name);
            }
        });
        return values;
    }

    private int scoreRecipe(FridgeRecommendation item, Set<String> tags) {
        if (tags.isEmpty()) return 0;
        Category category = database.categoryDao().findById(item.recipe.categoryId);
        String corpus = (item.recipe.title + " " + item.recipe.notes + " "
                + (category == null ? "" : category.name)).toLowerCase(Locale.ROOT);
        for (Ingredient ingredient : item.ingredients) corpus += " " + ingredient.name;
        int score = 0;
        if (tags.contains("清淡鲜美") && containsAny(corpus, "清蒸", "豆腐", "青菜", "西兰花", "鲜")) score += 2;
        if (tags.contains("家常下饭") && containsAny(corpus, "家常", "红烧", "炒", "下饭")) score += 2;
        if (tags.contains("香辣过瘾") && containsAny(corpus, "辣", "麻婆", "豆瓣", "花椒")) score += 2;
        if (tags.contains("减脂轻食") && containsAny(corpus, "减脂", "鸡胸", "沙拉", "轻食")) score += 2;
        if (tags.contains("暖胃汤羹") && containsAny(corpus, "汤", "羹", "煲")) score += 2;
        if (tags.contains("快手省时") && item.recipe.cookTime != null && item.recipe.cookTime <= 20) score += 2;
        return score;
    }

    private String classify(Recipe recipe) {
        Category category = database.categoryDao().findById(recipe.categoryId);
        String text = (recipe.title + " " + (category == null ? "" : category.name)).toLowerCase(Locale.ROOT);
        if (containsAny(text, "汤", "羹", "煲")) return "汤羹";
        if (containsAny(text, "烘焙", "甜", "蛋糕", "布丁")) return "甜点";
        if (containsAny(text, "减脂", "轻食", "西兰花", "青菜", "土豆", "豆腐")) return "素菜";
        return "主菜";
    }

    private boolean matchesAny(String ingredientName, List<String> inventoryNames) {
        for (String inventoryName : inventoryNames) if (ingredientMatches(ingredientName, inventoryName)) return true;
        return false;
    }

    private boolean ingredientMatches(String first, String second) {
        String left = normalizeIngredientName(first);
        String right = normalizeIngredientName(second);
        return left.equals(right) || left.contains(right) || right.contains(left);
    }

    private String normalizeIngredientName(String value) {
        String name = value == null ? "" : value.trim().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        if ("西红柿".equals(name) || "蕃茄".equals(name)) name = "番茄";
        if ("小青菜".equals(name) || "白菜".equals(name)) name = "青菜";
        if ("大葱".equals(name)) name = "葱";
        if ("生姜".equals(name)) name = "姜";
        if ("蒜头".equals(name)) name = "蒜";
        if (name.length() == 0) throw new IllegalArgumentException("食材名称不能为空");
        if (name.length() > 30) throw new IllegalArgumentException("食材名称不能超过30字");
        return name;
    }

    private String normalizeStorageType(String value) {
        if (FRIDGE.equals(value) || FREEZER.equals(value) || PANTRY.equals(value)) return value;
        return FRIDGE;
    }

    private int dishCountForGuests(int guestCount) {
        if (guestCount <= 2) return 3;
        if (guestCount <= 4) return 5;
        if (guestCount <= 6) return 7;
        return 9;
    }

    private int safeCookTime(Recipe recipe) { return recipe.cookTime == null ? 30 : recipe.cookTime; }
    private boolean containsRecipe(List<FridgeRecommendation> values, long id) {
        for (FridgeRecommendation item : values) if (item.recipe.id == id) return true;
        return false;
    }
    private boolean containsAny(String value, String... needles) {
        for (String needle : needles) if (value.contains(needle)) return true;
        return false;
    }
    private String join(List<String> values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) builder.append("、");
            builder.append(value);
        }
        return builder.toString();
    }
    private Plan requiredPlan(long planId) {
        Plan plan = database.planDao().findById(planId);
        if (plan == null) throw new IllegalArgumentException("方案不存在");
        return plan;
    }

    public static class SaveFridgeItemRequest {
        public long id;
        public long planId;
        public String name;
        public String amount;
        public String storageType;
    }
    public static class FridgeRecommendation {
        public Recipe recipe;
        public String menuType;
        public List<Ingredient> ingredients = new ArrayList<>();
        public int matchedCount;
        public int totalCount;
        public boolean complete;
        public List<Ingredient> missingIngredients = new ArrayList<>();
    }
    public static class BlindBoxResult { public FridgeRecommendation recommendation; }
    public static class IngredientSummary {
        public String name;
        public String amount;
        public List<String> amounts = new ArrayList<>();
    }
    public static class BanquetMenu {
        public int guestCount;
        public int recommendedDishCount;
        public int totalCookTime;
        public List<FridgeRecommendation> dishes = new ArrayList<>();
        public List<FridgeRecommendation> candidates = new ArrayList<>();
        public List<IngredientSummary> ingredients = new ArrayList<>();
        public List<IngredientSummary> missingIngredients = new ArrayList<>();
    }
}
