package com.freecat.myrecipe.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.room.Transaction;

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

public class PlanRepository {
    public static final String UNCATEGORIZED_NAME = "未分类";
    private static final String PREFERENCES = "blue_flavor_recipe";
    private static final String SELECTED_PLAN_ID = "selected_plan_id";
    private static final String[] DEFAULT_CATEGORY_NAMES = {
            UNCATEGORIZED_NAME, "家常小炒", "汤羹煲仔", "烘焙甜点", "减脂轻食"
    };

    private final AppDatabase database;
    private final SharedPreferences preferences;
    private final File imagesDir;
    private final LicenseManager licenseManager;

    public PlanRepository(Context context) {
        database = AppDatabase.getInstance(context);
        preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        imagesDir = new File(context.getApplicationContext().getFilesDir(), "images");
        licenseManager = new LicenseManager(context);
    }

    public BootstrapState getBootstrapState() {
        ensureInitialPlan();
        cleanOrphanImages();
        long selectedPlanId = getSelectedPlanId();
        List<Plan> plans = database.planDao().list();
        Plan selectedPlan = database.planDao().findById(selectedPlanId);
        if (selectedPlan == null && !plans.isEmpty()) {
            selectedPlan = plans.get(0);
            selectPlan(selectedPlan.id);
        }
        BootstrapState state = new BootstrapState();
        state.plans = plans;
        state.selectedPlanId = selectedPlan == null ? 0L : selectedPlan.id;
        state.categories = selectedPlan == null ? java.util.Collections.<Category>emptyList()
                : database.categoryDao().listByPlan(selectedPlan.id);
        state.recipes = selectedPlan == null ? java.util.Collections.<Recipe>emptyList()
                : database.recipeDao().listByPlan(selectedPlan.id);
        return state;
    }

    public Plan createPlan(String name) {
        licenseManager.requireActiveWriteAccess();
        final String normalizedName = requiredText(name, 30, "方案名称");
        return database.runInTransaction(() -> {
            if (database.planDao().findByName(normalizedName) != null) {
                throw new IllegalArgumentException("方案名称已存在");
            }
            long now = System.currentTimeMillis();
            Plan plan = new Plan();
            plan.name = normalizedName;
            plan.createdAt = now;
            plan.updatedAt = now;
            plan.lastOpenedAt = now;
            plan.id = database.planDao().insert(plan);
            createDefaultCategories(plan.id);
            return plan;
        });
    }

    public void renamePlan(long planId, String name) {
        licenseManager.requireActiveWriteAccess();
        final String normalizedName = requiredText(name, 30, "方案名称");
        database.runInTransaction(() -> {
            Plan plan = requiredPlan(planId);
            Plan sameNamePlan = database.planDao().findByName(normalizedName);
            if (sameNamePlan != null && sameNamePlan.id != plan.id) {
                throw new IllegalArgumentException("方案名称已存在");
            }
            plan.name = normalizedName;
            plan.updatedAt = System.currentTimeMillis();
            database.planDao().update(plan);
        });
    }

    public void selectPlan(long planId) {
        Plan plan = requiredPlan(planId);
        long now = System.currentTimeMillis();
        database.planDao().markOpened(plan.id, now);
        preferences.edit().putLong(SELECTED_PLAN_ID, plan.id).apply();
    }

    public void deletePlan(long planId) {
        licenseManager.requireActiveWriteAccess();
        Set<String> imageFileNames = collectPlanImageFileNames(planId);
        database.runInTransaction(() -> {
            if (database.planDao().count() <= 1) {
                throw new IllegalArgumentException("至少保留一个方案");
            }
            Plan plan = requiredPlan(planId);
            ensureNoCookingSession(plan.id);
            database.planDao().delete(plan);
            if (getSelectedPlanId() == planId) {
                List<Plan> remainingPlans = database.planDao().list();
                if (!remainingPlans.isEmpty()) {
                    selectPlan(remainingPlans.get(0).id);
                }
            }
        });
        deleteImageFiles(imageFileNames);
    }

    public void clearPlan(long planId) {
        licenseManager.requireActiveWriteAccess();
        Set<String> imageFileNames = collectPlanImageFileNames(planId);
        database.runInTransaction(() -> {
            Plan plan = requiredPlan(planId);
            ensureNoCookingSession(plan.id);
            database.recipeDao().deleteByPlan(planId);
        });
        deleteImageFiles(imageFileNames);
    }

    public Category createCategory(long planId, String name) {
        licenseManager.requireActiveWriteAccess();
        final String normalizedName = requiredText(name, 30, "分类名称");
        return database.runInTransaction(() -> {
            requiredPlan(planId);
            if (database.categoryDao().findByName(planId, normalizedName) != null) {
                throw new IllegalArgumentException("分类名称已存在");
            }
            Category category = new Category();
            category.planId = planId;
            category.name = normalizedName;
            category.system = false;
            category.sortOrder = database.categoryDao().countByPlan(planId);
            category.id = database.categoryDao().insert(category);
            return category;
        });
    }

    public void renameCategory(long categoryId, String name) {
        licenseManager.requireActiveWriteAccess();
        final String normalizedName = requiredText(name, 30, "分类名称");
        database.runInTransaction(() -> {
            Category category = requiredCategory(categoryId);
            if (category.system) {
                throw new IllegalArgumentException("未分类不可重命名");
            }
            Category sameNameCategory = database.categoryDao().findByName(category.planId, normalizedName);
            if (sameNameCategory != null && sameNameCategory.id != category.id) {
                throw new IllegalArgumentException("分类名称已存在");
            }
            category.name = normalizedName;
            database.categoryDao().update(category);
        });
    }

    public void deleteCategory(long categoryId) {
        licenseManager.requireActiveWriteAccess();
        database.runInTransaction(() -> {
            Category category = requiredCategory(categoryId);
            if (category.system) {
                throw new IllegalArgumentException("未分类不可删除");
            }
            Category uncategorized = database.categoryDao().findSystemCategory(category.planId);
            if (uncategorized == null) {
                throw new IllegalStateException("未找到未分类");
            }
            database.recipeDao().moveCategoryRecipes(category.id, uncategorized.id, System.currentTimeMillis());
            database.categoryDao().delete(category);
        });
    }

    public int getPlanRecipeCount(long planId) {
        requiredPlan(planId);
        return database.recipeDao().countByPlan(planId);
    }

    public PlanImpact getPlanImpact(long planId) {
        requiredPlan(planId);
        PlanImpact impact = new PlanImpact();
        impact.categoryCount = database.categoryDao().countByPlan(planId);
        impact.recipeCount = database.recipeDao().countByPlan(planId);
        impact.imageCount = collectPlanImageFileNames(planId).size();
        return impact;
    }

    public int getCategoryRecipeCount(long categoryId) {
        requiredCategory(categoryId);
        return database.recipeDao().countByCategory(categoryId);
    }

    private void ensureInitialPlan() {
        if (database.planDao().count() != 0) {
            return;
        }
        Plan initialPlan = database.runInTransaction(() -> {
            if (database.planDao().count() != 0) {
                return database.planDao().list().get(0);
            }
            long now = System.currentTimeMillis();
            Plan plan = new Plan();
            plan.name = "方案一";
            plan.createdAt = now;
            plan.updatedAt = now;
            plan.lastOpenedAt = now;
            plan.id = database.planDao().insert(plan);
            createDefaultCategories(plan.id);
            createBuiltInRecipes(plan.id);
            return plan;
        });
        preferences.edit().putLong(SELECTED_PLAN_ID, initialPlan.id).apply();
    }

    private void createDefaultCategories(long planId) {
        for (int i = 0; i < DEFAULT_CATEGORY_NAMES.length; i++) {
            Category category = new Category();
            category.planId = planId;
            category.name = DEFAULT_CATEGORY_NAMES[i];
            category.system = i == 0;
            category.sortOrder = i;
            database.categoryDao().insert(category);
        }
    }

    private void createBuiltInRecipes(long planId) {
        Category category = database.categoryDao().findByName(planId, "家常小炒");
        if (category == null) {
            category = database.categoryDao().findSystemCategory(planId);
        }
        if (category == null) {
            throw new IllegalStateException("未找到默认分类");
        }
        insertBuiltInRecipe(planId, category.id, "番茄炒蛋", 10, 1,
                new String[][]{{"番茄", "2个"}, {"鸡蛋", "3个"}, {"盐", "少许"}, {"白糖", "少许"}},
                new String[]{"番茄切块，鸡蛋打散后加少许盐。", "热油炒鸡蛋至凝固，盛出备用。", "余油下番茄炒出汁，加入白糖和盐调味。", "倒回鸡蛋翻炒均匀后出锅。"},
                new int[]{0, 60, 120, 30});
        insertBuiltInRecipe(planId, category.id, "红烧肉", 55, 3,
                new String[][]{{"五花肉", "500克"}, {"冰糖", "适量"}, {"葱", "适量"}, {"姜", "适量"}, {"八角", "2个"}, {"生抽", "适量"}, {"老抽", "少许"}, {"料酒", "适量"}},
                new String[]{"五花肉切块，冷水下锅焯水，撇去血沫后捞出。", "锅中放冰糖炒出糖色，下肉块翻炒至均匀上色。", "加入葱姜、八角、生抽、老抽和料酒炒香。", "加水没过肉，小火炖40分钟后大火收汁。"},
                new int[]{0, 0, 0, 2400});
        insertBuiltInRecipe(planId, category.id, "蒜蓉西兰花", 8, 1,
                new String[][]{{"西兰花", "1颗"}, {"蒜", "3瓣"}, {"盐", "少许"}, {"蚝油", "少许"}},
                new String[]{"西兰花掰成小朵，焯水1分钟后捞出沥干。", "蒜切末，热油爆香蒜末。", "下西兰花大火翻炒，加入盐和少许蚝油调味，炒1分钟出锅。"},
                new int[]{60, 0, 60});
        insertBuiltInRecipe(planId, category.id, "可乐鸡翅", 25, 2,
                new String[][]{{"鸡翅", "8个"}, {"可乐", "1罐"}, {"姜", "适量"}, {"生抽", "适量"}},
                new String[]{"鸡翅两面划刀，焯水或煎至微黄。", "加入姜片、生抽和可乐，可乐以没过鸡翅为宜。", "中火煮15分钟后，大火收汁至浓稠。"},
                new int[]{0, 0, 900});
        insertBuiltInRecipe(planId, category.id, "麻婆豆腐", 15, 2,
                new String[][]{{"嫩豆腐", "1盒"}, {"肉末", "100克"}, {"豆瓣酱", "1勺"}, {"蒜", "2瓣"}, {"花椒粉", "少许"}, {"葱花", "适量"}},
                new String[]{"嫩豆腐切块，在淡盐水中焯一下后捞出。", "炒香豆瓣酱、蒜末和肉末。", "加水烧开，放入豆腐煮3分钟。", "勾薄芡，撒花椒粉和葱花后出锅。"},
                new int[]{0, 0, 180, 0});
    }

    private void insertBuiltInRecipe(long planId, long categoryId, String title, int cookTime, int difficulty,
                                     String[][] ingredientValues, String[] stepDescriptions, int[] timerSeconds) {
        Recipe recipe = new Recipe();
        recipe.planId = planId;
        recipe.categoryId = categoryId;
        recipe.title = title;
        recipe.coverImage = null;
        recipe.cookTime = cookTime;
        recipe.difficulty = difficulty;
        recipe.notes = "";
        recipe.updatedAt = System.currentTimeMillis();
        recipe.id = database.recipeDao().insert(recipe);

        List<Ingredient> ingredients = new ArrayList<>();
        for (int index = 0; index < ingredientValues.length; index++) {
            Ingredient ingredient = new Ingredient();
            ingredient.recipeId = recipe.id;
            ingredient.name = ingredientValues[index][0];
            ingredient.amount = ingredientValues[index][1];
            ingredient.sortOrder = index;
            ingredients.add(ingredient);
        }
        database.ingredientDao().insertAll(ingredients);

        List<RecipeStep> steps = new ArrayList<>();
        for (int index = 0; index < stepDescriptions.length; index++) {
            RecipeStep step = new RecipeStep();
            step.recipeId = recipe.id;
            step.stepNumber = index + 1;
            step.description = stepDescriptions[index];
            step.stepImage = null;
            step.timerSeconds = timerSeconds[index];
            steps.add(step);
        }
        database.recipeStepDao().insertAll(steps);
    }

    private long getSelectedPlanId() {
        return preferences.getLong(SELECTED_PLAN_ID, 0L);
    }

    private Plan requiredPlan(long planId) {
        Plan plan = database.planDao().findById(planId);
        if (plan == null) {
            throw new IllegalArgumentException("方案不存在");
        }
        return plan;
    }

    private Category requiredCategory(long categoryId) {
        Category category = database.categoryDao().findById(categoryId);
        if (category == null) {
            throw new IllegalArgumentException("分类不存在");
        }
        return category;
    }

    private void ensureNoCookingSession(long planId) {
        if (database.cookingSessionDao().hasActiveSessionInPlan(planId)) {
            throw new IllegalStateException("当前方案有菜谱正在制作中，请先结束制作");
        }
    }

    private Set<String> collectPlanImageFileNames(long planId) {
        Set<String> imageFileNames = new HashSet<>();
        imageFileNames.addAll(database.recipeDao().listCoverImageNamesByPlan(planId));
        imageFileNames.addAll(database.recipeStepDao().listStepImageNamesByPlan(planId));
        return imageFileNames;
    }

    private void cleanOrphanImages() {
        File[] imageFiles = imagesDir.listFiles();
        if (imageFiles == null) {
            return;
        }
        Set<String> referencedImageFileNames = new HashSet<>();
        referencedImageFileNames.addAll(database.recipeDao().listAllCoverImageNames());
        referencedImageFileNames.addAll(database.recipeStepDao().listAllStepImageNames());
        try {
            File canonicalImagesDir = imagesDir.getCanonicalFile();
            for (File imageFile : imageFiles) {
                String fileName = imageFile.getName();
                if (!imageFile.isFile() || fileName.endsWith(".tmp") || !isSafeImageFileName(fileName)) {
                    continue;
                }
                File canonicalImageFile = imageFile.getCanonicalFile();
                if (canonicalImagesDir.equals(canonicalImageFile.getParentFile())
                        && !referencedImageFileNames.contains(fileName)) {
                    canonicalImageFile.delete();
                }
            }
        } catch (IOException ignored) {
            // 目录解析失败时不删除任何文件。
        }
    }

    private void deleteImageFiles(Set<String> imageFileNames) {
        for (String imageFileName : imageFileNames) {
            if (!isSafeImageFileName(imageFileName)) {
                continue;
            }
            try {
                File canonicalImagesDir = imagesDir.getCanonicalFile();
                File imageFile = new File(canonicalImagesDir, imageFileName).getCanonicalFile();
                if (canonicalImagesDir.equals(imageFile.getParentFile())) {
                    imageFile.delete();
                }
            } catch (IOException ignored) {
                // 图片文件清理失败不应影响已完成的数据删除。
            }
        }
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

    public static class BootstrapState {
        public List<Plan> plans;
        public long selectedPlanId;
        public List<Category> categories;
        public List<Recipe> recipes;
    }

    public static class PlanImpact {
        public int categoryCount;
        public int recipeCount;
        public int imageCount;
    }
}
