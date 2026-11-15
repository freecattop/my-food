package com.freecat.myrecipe.transfer;

import android.content.Context;

import com.freecat.myrecipe.db.AppDatabase;
import com.freecat.myrecipe.db.entity.Category;
import com.freecat.myrecipe.db.entity.Ingredient;
import com.freecat.myrecipe.db.entity.Plan;
import com.freecat.myrecipe.db.entity.Recipe;
import com.freecat.myrecipe.db.entity.RecipeStep;
import com.google.gson.Gson;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class RecipePackageExporter {
    private static final long SHARE_CACHE_MAX_AGE_MILLIS = 24L * 60L * 60L * 1000L;
    private final AppDatabase database;
    private final File imagesDir;
    private final File shareDir;
    private final Gson gson = new Gson();

    public RecipePackageExporter(Context context) {
        Context appContext = context.getApplicationContext();
        database = AppDatabase.getInstance(appContext);
        imagesDir = new File(appContext.getFilesDir(), "images");
        shareDir = new File(appContext.getCacheDir(), "share");
    }

    public ExportResult exportRecipe(long recipeId) throws IOException {
        Recipe recipe = database.recipeDao().findById(recipeId);
        if (recipe == null) {
            throw new IllegalArgumentException("菜谱不存在");
        }
        PackageData data = new PackageData();
        data.recipes.add(toExportRecipe(recipe));
        return writePackage("recipe", data);
    }

    public ExportRecipe getRecipeForQr(long recipeId) {
        Recipe recipe = database.recipeDao().findById(recipeId);
        if (recipe == null) {
            throw new IllegalArgumentException("菜谱不存在");
        }
        return toExportRecipe(recipe);
    }

    public ExportResult exportPlan(long planId, boolean backup) throws IOException {
        Plan plan = database.planDao().findById(planId);
        if (plan == null) {
            throw new IllegalArgumentException("方案不存在");
        }
        PackageData data = new PackageData();
        data.plans.add(toExportPlan(plan));
        return writePackage(backup ? "backup" : "plan", data);
    }

    public ExportResult exportAllBackup() throws IOException {
        PackageData data = new PackageData();
        for (Plan plan : database.planDao().list()) {
            data.plans.add(toExportPlan(plan));
        }
        return writePackage("backup", data);
    }

    private ExportPlan toExportPlan(Plan plan) {
        ExportPlan exported = new ExportPlan();
        exported.name = plan.name;
        for (Category category : database.categoryDao().listByPlan(plan.id)) {
            ExportCategory item = new ExportCategory();
            item.name = category.name;
            item.system = category.system;
            item.sortOrder = category.sortOrder;
            exported.categories.add(item);
        }
        for (Recipe recipe : database.recipeDao().listByPlan(plan.id)) {
            exported.recipes.add(toExportRecipe(recipe));
        }
        return exported;
    }

    private ExportRecipe toExportRecipe(Recipe recipe) {
        ExportRecipe exported = new ExportRecipe();
        exported.title = recipe.title;
        exported.coverImage = recipe.coverImage;
        exported.cookTime = recipe.cookTime;
        exported.difficulty = recipe.difficulty;
        exported.notes = recipe.notes;
        exported.updatedAt = recipe.updatedAt;
        exported.cookCount = recipe.cookCount;
        Category category = database.categoryDao().findById(recipe.categoryId);
        exported.categoryName = category == null ? "未分类" : category.name;
        for (Ingredient ingredient : database.ingredientDao().listByRecipe(recipe.id)) {
            ExportIngredient item = new ExportIngredient();
            item.name = ingredient.name;
            item.amount = ingredient.amount;
            item.sortOrder = ingredient.sortOrder;
            exported.ingredients.add(item);
        }
        for (RecipeStep step : database.recipeStepDao().listByRecipe(recipe.id)) {
            ExportStep item = new ExportStep();
            item.stepNumber = step.stepNumber;
            item.description = step.description;
            item.stepImage = step.stepImage;
            item.timerSeconds = step.timerSeconds;
            exported.steps.add(item);
        }
        return exported;
    }

    private ExportResult writePackage(String type, PackageData data) throws IOException {
        Set<String> imageNames = collectImageNames(data);
        PackageManifest manifest = new PackageManifest();
        manifest.type = type;
        manifest.formatVersion = 1;
        manifest.exportedAt = System.currentTimeMillis();
        manifest.stats.planCount = "recipe".equals(type) ? 0 : data.plans.size();
        manifest.stats.categoryCount = "recipe".equals(type) ? 1 : countCategories(data);
        manifest.stats.recipeCount = "recipe".equals(type) ? data.recipes.size() : countRecipes(data);
        manifest.stats.imageCount = imageNames.size();
        if (!shareDir.exists() && !shareDir.mkdirs()) {
            throw new IOException("无法创建分享目录");
        }
        cleanExpiredSharePackages();
        File output = new File(shareDir, "blue-flavor-" + UUID.randomUUID() + ".myrecipe");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(output))) {
            writeText(zip, "manifest.json", gson.toJson(manifest));
            writeText(zip, "data.json", gson.toJson(data));
            for (String imageName : imageNames) {
                File image = new File(imagesDir, imageName);
                if (!image.isFile()) {
                    throw new IOException("导出图片不存在：" + imageName);
                }
                zip.putNextEntry(new ZipEntry("images/" + imageName));
                try (BufferedInputStream input = new BufferedInputStream(new FileInputStream(image))) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        zip.write(buffer, 0, count);
                    }
                }
                zip.closeEntry();
            }
        } catch (IOException exception) {
            output.delete();
            throw exception;
        }
        ExportResult result = new ExportResult();
        result.file = output;
        result.fileName = output.getName();
        result.stats = manifest.stats;
        return result;
    }

    private void cleanExpiredSharePackages() {
        File[] files = shareDir.listFiles();
        if (files == null) {
            return;
        }
        long expiredBefore = System.currentTimeMillis() - SHARE_CACHE_MAX_AGE_MILLIS;
        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(".myrecipe")
                    && file.lastModified() < expiredBefore) {
                file.delete();
            }
        }
    }

    private Set<String> collectImageNames(PackageData data) {
        Set<String> names = new HashSet<>();
        for (ExportRecipe recipe : data.recipes) {
            collectRecipeImages(recipe, names);
        }
        for (ExportPlan plan : data.plans) {
            for (ExportRecipe recipe : plan.recipes) {
                collectRecipeImages(recipe, names);
            }
        }
        return names;
    }

    private void collectRecipeImages(ExportRecipe recipe, Set<String> names) {
        if (recipe.coverImage != null && recipe.coverImage.length() > 0) {
            names.add(recipe.coverImage);
        }
        for (ExportStep step : recipe.steps) {
            if (step.stepImage != null && step.stepImage.length() > 0) {
                names.add(step.stepImage);
            }
        }
    }

    private int countCategories(PackageData data) {
        int count = 0;
        for (ExportPlan plan : data.plans) {
            count += plan.categories.size();
        }
        return count;
    }

    private int countRecipes(PackageData data) {
        int count = data.recipes.size();
        for (ExportPlan plan : data.plans) {
            count += plan.recipes.size();
        }
        return count;
    }

    private void writeText(ZipOutputStream zip, String name, String value) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    public static class ExportResult {
        public File file;
        public String fileName;
        public PackageStats stats;
    }

    public static class PackageManifest {
        public String type;
        public int formatVersion;
        public long exportedAt;
        public PackageStats stats = new PackageStats();
    }

    public static class PackageStats {
        public int planCount;
        public int categoryCount;
        public int recipeCount;
        public int imageCount;
    }

    public static class PackageData {
        public List<ExportPlan> plans = new ArrayList<>();
        public List<ExportRecipe> recipes = new ArrayList<>();
    }

    public static class ExportPlan {
        public String name;
        public List<ExportCategory> categories = new ArrayList<>();
        public List<ExportRecipe> recipes = new ArrayList<>();
    }

    public static class ExportCategory {
        public String name;
        public boolean system;
        public int sortOrder;
    }

    public static class ExportRecipe {
        public String categoryName;
        public String title;
        public String coverImage;
        public Integer cookTime;
        public int difficulty;
        public String notes;
        public long updatedAt;
        public int cookCount;
        public List<ExportIngredient> ingredients = new ArrayList<>();
        public List<ExportStep> steps = new ArrayList<>();
    }

    public static class ExportIngredient {
        public String name;
        public String amount;
        public int sortOrder;
    }

    public static class ExportStep {
        public int stepNumber;
        public String description;
        public String stepImage;
        public int timerSeconds;
    }
}
