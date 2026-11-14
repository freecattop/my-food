package com.freecat.myrecipe.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.room.Transaction;

import com.freecat.myrecipe.db.AppDatabase;
import com.freecat.myrecipe.db.entity.Category;
import com.freecat.myrecipe.db.entity.Plan;
import com.freecat.myrecipe.db.entity.Recipe;

import java.io.File;
import java.io.IOException;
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

    public PlanRepository(Context context) {
        database = AppDatabase.getInstance(context);
        preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        imagesDir = new File(context.getApplicationContext().getFilesDir(), "images");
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
        Set<String> imageFileNames = collectPlanImageFileNames(planId);
        database.runInTransaction(() -> {
            Plan plan = requiredPlan(planId);
            ensureNoCookingSession(plan.id);
            database.recipeDao().deleteByPlan(planId);
        });
        deleteImageFiles(imageFileNames);
    }

    public Category createCategory(long planId, String name) {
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
        if (database.planDao().count() == 0) {
            Plan initialPlan = createPlan("方案一");
            preferences.edit().putLong(SELECTED_PLAN_ID, initialPlan.id).apply();
        }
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
