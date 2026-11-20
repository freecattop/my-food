package com.freecat.myrecipe.data;

import android.content.Context;

import com.freecat.myrecipe.db.AppDatabase;
import com.freecat.myrecipe.db.entity.Category;
import com.freecat.myrecipe.db.entity.Ingredient;
import com.freecat.myrecipe.db.entity.Plan;
import com.freecat.myrecipe.db.entity.Recipe;
import com.freecat.myrecipe.db.entity.RecipeStep;
import com.freecat.myrecipe.license.LicenseManager;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class RecipeRepository {
    private static final int DEFAULT_DIFFICULTY = 3;
    private static final int MAX_TITLE_LENGTH = 60;
    private static final int MAX_STEP_DESCRIPTION_LENGTH = 1000;
    private static final int MAX_COOK_TIME_MINUTES = 1440;
    private static final int MAX_TIMER_SECONDS = 86400;

    private final AppDatabase database;
    private final File imagesDir;
    private final LicenseManager licenseManager;

    public RecipeRepository(Context context) {
        database = AppDatabase.getInstance(context);
        imagesDir = new File(context.getApplicationContext().getFilesDir(), "images");
        licenseManager = new LicenseManager(context);
    }

    public RecipeDetail getRecipeDetail(long recipeId) {
        Recipe recipe = requiredRecipe(recipeId);
        RecipeDetail detail = new RecipeDetail();
        detail.recipe = recipe;
        detail.ingredients = database.ingredientDao().listByRecipe(recipeId);
        detail.steps = database.recipeStepDao().listByRecipe(recipeId);
        detail.cooking = database.cookingSessionDao().isRecipeInActiveSession(recipeId);
        return detail;
    }

    public RecipeDetail saveRecipe(SaveRecipeRequest request) {
        licenseManager.requireActiveWriteAccess();
        if (request == null) {
            throw new IllegalArgumentException("菜谱数据无效");
        }
        final String title = requiredText(request.title, MAX_TITLE_LENGTH, "菜谱名称");
        final String coverImage = normalizeImageFileName(request.coverImage);
        final Integer cookTime = normalizeCookTime(request.cookTime);
        final int difficulty = normalizeDifficulty(request.difficulty);
        final String notes = request.notes == null ? "" : request.notes.trim();
        final List<SaveIngredient> ingredients = normalizeIngredients(request.ingredients);
        final List<SaveStep> steps = normalizeSteps(request.steps);
        final long recipeId = request.id;
        final Set<String> oldImageFileNames = recipeId > 0
                ? collectRecipeImageFileNames(recipeId)
                : new HashSet<String>();

        long savedRecipeId = database.runInTransaction(() -> {
            Plan plan = requiredPlan(request.planId);
            Category category = resolveCategory(plan.id, request.categoryId);
            Recipe recipe;
            if (recipeId > 0) {
                recipe = requiredRecipe(recipeId);
                if (recipe.planId != plan.id) {
                    throw new IllegalArgumentException("不能将菜谱移动到其他方案");
                }
                ensureNotCooking(recipe.id);
            } else {
                recipe = new Recipe();
                recipe.planId = plan.id;
            }

            recipe.categoryId = category.id;
            recipe.title = title;
            recipe.coverImage = coverImage;
            recipe.cookTime = cookTime;
            recipe.difficulty = difficulty;
            recipe.notes = notes;
            recipe.updatedAt = System.currentTimeMillis();
            if (recipeId > 0) {
                database.recipeDao().update(recipe);
                database.ingredientDao().deleteByRecipe(recipe.id);
                database.recipeStepDao().deleteByRecipe(recipe.id);
            } else {
                recipe.id = database.recipeDao().insert(recipe);
            }

            insertIngredients(recipe.id, ingredients);
            insertSteps(recipe.id, steps);
            return recipe.id;
        });

        deleteUnreferencedImages(oldImageFileNames);
        return getRecipeDetail(savedRecipeId);
    }

    public void deleteRecipe(long recipeId) {
        licenseManager.requireActiveWriteAccess();
        Set<String> imageFileNames = collectRecipeImageFileNames(recipeId);
        database.runInTransaction(() -> {
            Recipe recipe = requiredRecipe(recipeId);
            ensureNotCooking(recipe.id);
            database.recipeDao().delete(recipe);
        });
        deleteUnreferencedImages(imageFileNames);
    }

    public List<Recipe> searchRecipes(long planId, long categoryId, String keyword) {
        requiredPlan(planId);
        if (categoryId > 0) {
            Category category = requiredCategory(categoryId);
            if (category.planId != planId) {
                throw new IllegalArgumentException("分类不属于当前方案");
            }
        }
        return database.recipeDao().searchByPlan(planId, Math.max(categoryId, 0L), normalizeKeyword(keyword));
    }

    private void insertIngredients(long recipeId, List<SaveIngredient> items) {
        List<Ingredient> ingredients = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            SaveIngredient item = items.get(i);
            Ingredient ingredient = new Ingredient();
            ingredient.recipeId = recipeId;
            ingredient.name = item.name;
            ingredient.amount = item.amount;
            ingredient.sortOrder = i;
            ingredients.add(ingredient);
        }
        if (!ingredients.isEmpty()) {
            database.ingredientDao().insertAll(ingredients);
        }
    }

    private void insertSteps(long recipeId, List<SaveStep> items) {
        List<RecipeStep> steps = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            SaveStep item = items.get(i);
            RecipeStep step = new RecipeStep();
            step.recipeId = recipeId;
            step.stepNumber = i + 1;
            step.description = item.description;
            step.stepImage = item.stepImage;
            step.timerSeconds = item.timerSeconds == null ? 0 : item.timerSeconds;
            steps.add(step);
        }
        database.recipeStepDao().insertAll(steps);
    }

    private Category resolveCategory(long planId, long categoryId) {
        if (categoryId > 0) {
            Category category = requiredCategory(categoryId);
            if (category.planId != planId) {
                throw new IllegalArgumentException("分类不属于当前方案");
            }
            return category;
        }
        Category uncategorized = database.categoryDao().findSystemCategory(planId);
        if (uncategorized == null) {
            throw new IllegalStateException("未找到未分类");
        }
        return uncategorized;
    }

    private List<SaveIngredient> normalizeIngredients(List<SaveIngredient> requestedIngredients) {
        List<SaveIngredient> ingredients = new ArrayList<>();
        if (requestedIngredients == null) {
            return ingredients;
        }
        for (SaveIngredient requested : requestedIngredients) {
            if (requested == null) {
                continue;
            }
            String name = requested.name == null ? "" : requested.name.trim();
            if (name.length() == 0) {
                continue;
            }
            SaveIngredient ingredient = new SaveIngredient();
            ingredient.name = name;
            ingredient.amount = requested.amount == null ? "" : requested.amount.trim();
            ingredients.add(ingredient);
        }
        return ingredients;
    }

    private List<SaveStep> normalizeSteps(List<SaveStep> requestedSteps) {
        if (requestedSteps == null || requestedSteps.isEmpty()) {
            throw new IllegalArgumentException("至少保留一个步骤");
        }
        List<SaveStep> steps = new ArrayList<>();
        for (SaveStep requested : requestedSteps) {
            if (requested == null) {
                throw new IllegalArgumentException("步骤数据无效");
            }
            SaveStep step = new SaveStep();
            step.description = requiredText(requested.description, MAX_STEP_DESCRIPTION_LENGTH, "步骤描述");
            step.stepImage = normalizeImageFileName(requested.stepImage);
            if (requested.timerSeconds != null && requested.timerSeconds != 0) {
                if (requested.timerSeconds < 1 || requested.timerSeconds > MAX_TIMER_SECONDS) {
                    throw new IllegalArgumentException("步骤计时需在1秒至24小时之间");
                }
                step.timerSeconds = requested.timerSeconds;
            }
            steps.add(step);
        }
        return steps;
    }

    private Integer normalizeCookTime(Integer cookTime) {
        if (cookTime == null || cookTime == 0) {
            return null;
        }
        if (cookTime < 1 || cookTime > MAX_COOK_TIME_MINUTES) {
            throw new IllegalArgumentException("用时需在1至1440分钟之间");
        }
        return cookTime;
    }

    private int normalizeDifficulty(int difficulty) {
        int normalizedDifficulty = difficulty == 0 ? DEFAULT_DIFFICULTY : difficulty;
        if (normalizedDifficulty < 1 || normalizedDifficulty > 5) {
            throw new IllegalArgumentException("难度值无效");
        }
        return normalizedDifficulty;
    }

    private String normalizeImageFileName(String imageFileName) {
        if (imageFileName == null || imageFileName.length() == 0) {
            return null;
        }
        if (!isSafeImageFileName(imageFileName)) {
            throw new IllegalArgumentException("图片文件名无效");
        }
        return imageFileName;
    }

    private String normalizeKeyword(String keyword) {
        return keyword == null ? "" : keyword.trim();
    }

    private Set<String> collectRecipeImageFileNames(long recipeId) {
        Set<String> imageFileNames = new HashSet<>();
        Recipe recipe = requiredRecipe(recipeId);
        if (recipe.coverImage != null) {
            imageFileNames.add(recipe.coverImage);
        }
        imageFileNames.addAll(database.recipeStepDao().listStepImageNamesByRecipe(recipeId));
        return imageFileNames;
    }

    private void deleteUnreferencedImages(Set<String> imageFileNames) {
        for (String imageFileName : imageFileNames) {
            if (!isSafeImageFileName(imageFileName) || isImageReferenced(imageFileName)) {
                continue;
            }
            try {
                File canonicalImagesDir = imagesDir.getCanonicalFile();
                File imageFile = new File(canonicalImagesDir, imageFileName).getCanonicalFile();
                if (canonicalImagesDir.equals(imageFile.getParentFile())) {
                    imageFile.delete();
                }
            } catch (IOException ignored) {
                // 图片删除失败不应影响已完成的数据库事务。
            }
        }
    }

    private boolean isImageReferenced(String imageFileName) {
        return database.recipeDao().countByCoverImage(imageFileName) > 0
                || database.recipeStepDao().countByStepImage(imageFileName) > 0;
    }

    private boolean isSafeImageFileName(String imageFileName) {
        return imageFileName != null
                && imageFileName.equals(imageFileName.trim())
                && imageFileName.length() > 0
                && !imageFileName.equals(".")
                && !imageFileName.equals("..")
                && !imageFileName.contains("..")
                && !imageFileName.contains("/")
                && !imageFileName.contains("\\")
                && !imageFileName.contains(File.separator);
    }

    private void ensureNotCooking(long recipeId) {
        if (database.cookingSessionDao().isRecipeInActiveSession(recipeId)) {
            throw new IllegalStateException("正在制作的菜谱不可编辑或删除");
        }
    }

    private Plan requiredPlan(long planId) {
        Plan plan = database.planDao().findById(planId);
        if (plan == null) {
            throw new IllegalArgumentException("方案不存在");
        }
        return plan;
    }

    private Recipe requiredRecipe(long recipeId) {
        Recipe recipe = database.recipeDao().findById(recipeId);
        if (recipe == null) {
            throw new IllegalArgumentException("菜谱不存在");
        }
        return recipe;
    }

    private Category requiredCategory(long categoryId) {
        Category category = database.categoryDao().findById(categoryId);
        if (category == null) {
            throw new IllegalArgumentException("分类不存在");
        }
        return category;
    }

    private String requiredText(String value, int maxLength, String fieldName) {
        String normalizedValue = value == null ? "" : value.trim();
        if (normalizedValue.length() == 0) {
            throw new IllegalArgumentException(fieldName + "不能为空");
        }
        if (normalizedValue.length() > maxLength) {
            throw new IllegalArgumentException(fieldName + "不能超过" + maxLength + "字");
        }
        return normalizedValue;
    }

    public static class RecipeDetail {
        public Recipe recipe;
        public List<Ingredient> ingredients;
        public List<RecipeStep> steps;
        public boolean cooking;
    }

    public static class SaveRecipeRequest {
        public long id;
        public long planId;
        public long categoryId;
        public String title;
        public String coverImage;
        public Integer cookTime;
        public int difficulty;
        public String notes;
        public List<SaveIngredient> ingredients;
        public List<SaveStep> steps;
    }

    public static class SaveIngredient {
        public String name;
        public String amount;
    }

    public static class SaveStep {
        public String description;
        public String stepImage;
        public Integer timerSeconds;
    }
}
