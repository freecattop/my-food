package com.freecat.myrecipe.transfer;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.StatFs;

import com.freecat.myrecipe.db.AppDatabase;
import com.freecat.myrecipe.db.entity.Category;
import com.freecat.myrecipe.db.entity.Ingredient;
import com.freecat.myrecipe.db.entity.Plan;
import com.freecat.myrecipe.db.entity.Recipe;
import com.freecat.myrecipe.db.entity.RecipeStep;
import com.google.gson.Gson;
import com.freecat.myrecipe.license.LicenseManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class RecipePackageImporter {
    private static final long MAX_UNZIPPED_BYTES = 200L * 1024L * 1024L;
    private static final int MAX_ZIP_ENTRIES = 2000;
    private static final String PREFERENCES = "blue_flavor_recipe";
    private static final String SELECTED_PLAN_ID = "selected_plan_id";
    private static final String UNCATEGORIZED_NAME = "未分类";
    private static final String[] DEFAULT_CATEGORY_NAMES = {
            UNCATEGORIZED_NAME, "家常小炒", "汤羹煲仔", "烘焙甜点", "减脂轻食"
    };

    private final Context context;
    private final AppDatabase database;
    private final File imagesDir;
    private final Gson gson = new Gson();
    private final LicenseManager licenseManager;
    private final Map<String, PreparedImport> preparedImports = new HashMap<>();

    public RecipePackageImporter(Context context) {
        this.context = context.getApplicationContext();
        database = AppDatabase.getInstance(this.context);
        imagesDir = new File(this.context.getFilesDir(), "images");
        licenseManager = new LicenseManager(this.context);
    }

    public synchronized ImportPreviewResult prepareImport(Uri uri) throws IOException {
        if (uri == null) {
            throw new IllegalArgumentException("未选择导入文件");
        }
        File temporaryDir = new File(context.getCacheDir(), "import_preview_" + UUID.randomUUID());
        if (!temporaryDir.mkdirs()) {
            throw new IOException("无法创建导入预览目录");
        }
        try {
            unzipSafely(uri, temporaryDir);
            RecipePackageExporter.PackageManifest manifest = readJson(
                    new File(temporaryDir, "manifest.json"), RecipePackageExporter.PackageManifest.class, "导入包缺少清单");
            RecipePackageExporter.PackageData data = readJson(
                    new File(temporaryDir, "data.json"), RecipePackageExporter.PackageData.class, "导入包数据无效");
            validatePackage(manifest, data, temporaryDir);
            String token = UUID.randomUUID().toString();
            PreparedImport prepared = new PreparedImport();
            prepared.temporaryDir = temporaryDir;
            prepared.manifest = manifest;
            prepared.data = data;
            prepared.imageNames = collectImageNames(data);
            preparedImports.put(token, prepared);
            return toPreview(token, prepared);
        } catch (IOException | RuntimeException exception) {
            deleteRecursively(temporaryDir);
            throw exception;
        }
    }

    public synchronized ImportPreviewResult prepareQrImport(RecipePackageExporter.ExportRecipe recipe) throws IOException {
        File temporaryDir = new File(context.getCacheDir(), "import_preview_" + UUID.randomUUID());
        if (!temporaryDir.mkdirs()) {
            throw new IOException("无法创建导入预览目录");
        }
        try {
            RecipePackageExporter.PackageManifest manifest = new RecipePackageExporter.PackageManifest();
            manifest.type = "recipe";
            manifest.formatVersion = 1;
            manifest.exportedAt = System.currentTimeMillis();
            manifest.stats.planCount = 0;
            manifest.stats.categoryCount = 1;
            manifest.stats.recipeCount = 1;
            manifest.stats.imageCount = 0;
            RecipePackageExporter.PackageData data = new RecipePackageExporter.PackageData();
            data.recipes.add(recipe);
            validatePackage(manifest, data, temporaryDir);
            String token = UUID.randomUUID().toString();
            PreparedImport prepared = new PreparedImport();
            prepared.temporaryDir = temporaryDir;
            prepared.manifest = manifest;
            prepared.data = data;
            prepared.imageNames = new HashSet<>();
            preparedImports.put(token, prepared);
            return toPreview(token, prepared);
        } catch (IOException | RuntimeException exception) {
            deleteRecursively(temporaryDir);
            throw exception;
        }
    }

    public synchronized ImportCommitResult commitImport(String previewToken, long targetPlanId) throws IOException {
        return commitImport(previewToken, targetPlanId, null);
    }

    public synchronized ImportCommitResult commitImport(String previewToken, long targetPlanId, String customTitle) throws IOException {
        licenseManager.requireActiveWriteAccess();
        PreparedImport prepared = preparedImports.get(previewToken);
        if (prepared == null) {
            throw new IllegalArgumentException("导入预览已失效，请重新选择文件");
        }
        final String normalizedTitle = normalizeCustomTitle(prepared, customTitle);
        List<File> copiedImages = new ArrayList<>();
        try {
            if (database.cookingSessionDao().findActiveSession() != null) {
                throw new IllegalStateException("正在制作菜谱中，请先结束制作后再导入");
            }
            preparedImports.remove(previewToken);
            Map<String, String> imageNames = copyImages(prepared, copiedImages);
            ImportCommitResult result = database.runInTransaction(() -> commit(prepared, targetPlanId, imageNames, normalizedTitle));
            if (result.planId > 0) {
                context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                        .edit()
                        .putLong(SELECTED_PLAN_ID, result.planId)
                        .apply();
            }
            return result;
        } catch (IOException | RuntimeException exception) {
            for (File file : copiedImages) {
                file.delete();
            }
            throw exception;
        } finally {
            deleteRecursively(prepared.temporaryDir);
        }
    }

    public synchronized void discardImportPreview(String previewToken) {
        PreparedImport prepared = preparedImports.remove(previewToken);
        if (prepared != null) {
            deleteRecursively(prepared.temporaryDir);
        }
    }

    private void unzipSafely(Uri uri, File temporaryDir) throws IOException {
        long totalBytes = 0L;
        int entryCount = 0;
        Set<String> entryNames = new HashSet<>();
        try (InputStream source = context.getContentResolver().openInputStream(uri)) {
            if (source == null) {
                throw new IOException("无法读取导入文件");
            }
            try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(source))) {
                ZipEntry entry;
                byte[] buffer = new byte[8192];
                while ((entry = zip.getNextEntry()) != null) {
                    entryCount++;
                    String name = entry.getName();
                    if (entryCount > MAX_ZIP_ENTRIES || !isSafeEntryName(name) || !entryNames.add(name)) {
                        throw new IOException("导入包包含不安全的文件条目");
                    }
                    if (entry.isDirectory()) {
                        zip.closeEntry();
                        continue;
                    }
                    File output = new File(temporaryDir, name);
                    File canonicalRoot = temporaryDir.getCanonicalFile();
                    File canonicalOutput = output.getCanonicalFile();
                    if (!canonicalOutput.getPath().startsWith(canonicalRoot.getPath() + File.separator)) {
                        throw new IOException("导入包路径不安全");
                    }
                    File parent = canonicalOutput.getParentFile();
                    if (parent == null || (!parent.exists() && !parent.mkdirs())) {
                        throw new IOException("无法创建导入临时目录");
                    }
                    try (BufferedOutputStream destination = new BufferedOutputStream(new FileOutputStream(canonicalOutput))) {
                        int count;
                        while ((count = zip.read(buffer)) != -1) {
                            totalBytes += count;
                            if (totalBytes > MAX_UNZIPPED_BYTES) {
                                throw new IOException("导入包解压后超过 200MB 限制");
                            }
                            destination.write(buffer, 0, count);
                        }
                    }
                    zip.closeEntry();
                }
            }
        }
    }

    private void validatePackage(RecipePackageExporter.PackageManifest manifest,
                                 RecipePackageExporter.PackageData data, File temporaryDir) throws IOException {
        if (manifest == null || !isSupportedType(manifest.type) || data == null) {
            throw new IOException("不是受支持的菜谱导入包");
        }
        if (data.plans == null) {
            data.plans = new ArrayList<>();
        }
        if (data.recipes == null) {
            data.recipes = new ArrayList<>();
        }
        if ("recipe".equals(manifest.type) && data.recipes.size() != 1) {
            throw new IOException("单菜谱分享包不包含菜谱数据");
        }
        if (!"recipe".equals(manifest.type) && data.plans.isEmpty()) {
            throw new IOException("方案导入包不包含方案数据");
        }
        for (RecipePackageExporter.ExportPlan plan : data.plans) {
            if (plan == null || isBlank(plan.name) || plan.name.trim().length() > 30) {
                throw new IOException("导入包包含无效方案名称");
            }
            if (plan.categories == null) {
                plan.categories = new ArrayList<>();
            }
            for (RecipePackageExporter.ExportCategory category : plan.categories) {
                if (category == null || isBlank(category.name) || category.name.trim().length() > 30) {
                    throw new IOException("导入包包含无效分类名称");
                }
            }
        }
        for (RecipePackageExporter.ExportRecipe recipe : allRecipes(data)) {
            validateRecipe(recipe, temporaryDir);
        }
        long requiredSpace = directorySize(temporaryDir) + 10L * 1024L * 1024L;
        StatFs statFs = new StatFs(context.getFilesDir().getAbsolutePath());
        if (statFs.getAvailableBytes() < requiredSpace) {
            throw new IOException("设备可用存储空间不足，无法导入图片");
        }
    }

    private void validateRecipe(RecipePackageExporter.ExportRecipe recipe, File temporaryDir) throws IOException {
        if (recipe == null || isBlank(recipe.title) || recipe.title.trim().length() > 60) {
            throw new IOException("导入包包含无效菜谱名称");
        }
        if (!isBlank(recipe.categoryName) && recipe.categoryName.trim().length() > 30) {
            throw new IOException("导入包包含无效分类名称");
        }
        if (recipe.cookTime != null && (recipe.cookTime < 1 || recipe.cookTime > 1440)) {
            throw new IOException("导入包包含无效用时");
        }
        if (recipe.steps == null || recipe.steps.isEmpty()) {
            throw new IOException("导入菜谱至少需要一个步骤");
        }
        if (recipe.ingredients == null) {
            recipe.ingredients = new ArrayList<>();
        }
        for (RecipePackageExporter.ExportStep step : recipe.steps) {
            if (step == null || isBlank(step.description) || step.description.trim().length() > 1000
                    || step.timerSeconds < 0 || step.timerSeconds > 86400) {
                throw new IOException("导入包包含无效烹饪步骤");
            }
            validateImageReference(step.stepImage, temporaryDir);
        }
        validateImageReference(recipe.coverImage, temporaryDir);
    }

    private void validateImageReference(String imageName, File temporaryDir) throws IOException {
        if (isBlank(imageName)) {
            return;
        }
        if (!isSafeImageName(imageName)) {
            throw new IOException("导入包图片文件名不安全");
        }
        File image = new File(new File(temporaryDir, "images"), imageName);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(image.getAbsolutePath(), options);
        if (!image.isFile() || options.outWidth < 1 || options.outHeight < 1) {
            throw new IOException("导入包引用的图片不存在或已损坏");
        }
    }

    private Map<String, String> copyImages(PreparedImport prepared, List<File> copiedImages) throws IOException {
        Map<String, String> names = new HashMap<>();
        if (!imagesDir.exists() && !imagesDir.mkdirs()) {
            throw new IOException("无法创建图片存储目录");
        }
        for (String sourceName : prepared.imageNames) {
            String targetName = UUID.randomUUID().toString() + ".jpg";
            File source = new File(new File(prepared.temporaryDir, "images"), sourceName);
            File target = new File(imagesDir, targetName);
            copyFile(source, target);
            copiedImages.add(target);
            names.put(sourceName, targetName);
        }
        return names;
    }

    private ImportCommitResult commit(PreparedImport prepared, long targetPlanId, Map<String, String> imageNames,
                                      String customTitle) {
        ImportCommitResult result = new ImportCommitResult();
        boolean removeInitialPlan = "backup".equals(prepared.manifest.type) && isInitialEmptyPlan();
        Plan initialPlan = removeInitialPlan ? database.planDao().findByName("方案一") : null;
        if ("recipe".equals(prepared.manifest.type)) {
            Plan targetPlan = database.planDao().findById(targetPlanId);
            if (targetPlan == null) {
                throw new IllegalArgumentException("请选择有效的目标方案");
            }
            for (RecipePackageExporter.ExportRecipe recipe : prepared.data.recipes) {
                long recipeId = importRecipe(targetPlan.id, recipe, imageNames, customTitle, false);
                if (result.recipeId == 0) {
                    result.recipeId = recipeId;
                }
                result.importedRecipeCount++;
            }
            result.planId = targetPlan.id;
            return result;
        }
        for (RecipePackageExporter.ExportPlan sourcePlan : prepared.data.plans) {
            Plan createdPlan = createImportedPlan(sourcePlan == null ? null : sourcePlan.name);
            createDefaultCategories(createdPlan.id);
            if (sourcePlan != null) {
                for (RecipePackageExporter.ExportCategory category : sourcePlan.categories) {
                    ensureCategory(createdPlan.id, category == null ? null : category.name);
                }
                for (RecipePackageExporter.ExportRecipe recipe : sourcePlan.recipes) {
                    long recipeId = importRecipe(createdPlan.id, recipe, imageNames, null,
                            "backup".equals(prepared.manifest.type));
                    if (result.recipeId == 0) {
                        result.recipeId = recipeId;
                    }
                    result.importedRecipeCount++;
                }
            }
            if (result.planId == 0) {
                result.planId = createdPlan.id;
            }
            result.importedPlanCount++;
        }
        if (initialPlan != null) {
            database.planDao().delete(initialPlan);
        }
        return result;
    }

    private long importRecipe(long planId, RecipePackageExporter.ExportRecipe source, Map<String, String> imageNames,
                              String customTitle, boolean restoreCookCount) {
        Category category = ensureCategory(planId, source.categoryName);
        Recipe recipe = new Recipe();
        recipe.planId = planId;
        recipe.categoryId = category.id;
        recipe.title = customTitle == null ? source.title.trim() : customTitle;
        recipe.coverImage = remapImage(source.coverImage, imageNames);
        recipe.cookTime = source.cookTime;
        recipe.difficulty = source.difficulty < 1 || source.difficulty > 5 ? 3 : source.difficulty;
        recipe.notes = source.notes == null ? "" : source.notes;
        recipe.updatedAt = source.updatedAt > 0 ? source.updatedAt : System.currentTimeMillis();
        recipe.cookCount = restoreCookCount ? Math.max(0, source.cookCount) : 0;
        recipe.id = database.recipeDao().insert(recipe);
        List<Ingredient> ingredients = new ArrayList<>();
        for (int index = 0; index < source.ingredients.size(); index++) {
            RecipePackageExporter.ExportIngredient item = source.ingredients.get(index);
            if (item == null || isBlank(item.name)) {
                continue;
            }
            Ingredient ingredient = new Ingredient();
            ingredient.recipeId = recipe.id;
            ingredient.name = item.name.trim();
            ingredient.amount = item.amount == null ? "" : item.amount.trim();
            ingredient.sortOrder = index;
            ingredients.add(ingredient);
        }
        if (!ingredients.isEmpty()) {
            database.ingredientDao().insertAll(ingredients);
        }
        List<RecipeStep> steps = new ArrayList<>();
        for (int index = 0; index < source.steps.size(); index++) {
            RecipePackageExporter.ExportStep item = source.steps.get(index);
            RecipeStep step = new RecipeStep();
            step.recipeId = recipe.id;
            step.stepNumber = index + 1;
            step.description = item.description.trim();
            step.stepImage = remapImage(item.stepImage, imageNames);
            step.timerSeconds = item.timerSeconds;
            steps.add(step);
        }
        database.recipeStepDao().insertAll(steps);
        return recipe.id;
    }

    private String normalizeCustomTitle(PreparedImport prepared, String customTitle) {
        if (!"recipe".equals(prepared.manifest.type) || customTitle == null) {
            return null;
        }
        String normalizedTitle = customTitle.trim();
        if (normalizedTitle.length() > 60) {
            throw new IllegalArgumentException("菜谱名称不能超过60字");
        }
        return normalizedTitle.length() == 0 ? null : normalizedTitle;
    }

    private Plan createImportedPlan(String requestedName) {
        String baseName = isBlank(requestedName) ? "导入方案" : requestedName.trim();
        String name = baseName;
        if (database.planDao().findByName(name) != null) {
            name = baseName + "（导入）";
            int number = 2;
            while (database.planDao().findByName(name) != null) {
                name = baseName + "（导入" + number++ + "）";
            }
        }
        long now = System.currentTimeMillis();
        Plan plan = new Plan();
        plan.name = name;
        plan.createdAt = now;
        plan.updatedAt = now;
        plan.lastOpenedAt = now;
        plan.id = database.planDao().insert(plan);
        return plan;
    }

    private void createDefaultCategories(long planId) {
        for (int index = 0; index < DEFAULT_CATEGORY_NAMES.length; index++) {
            Category category = new Category();
            category.planId = planId;
            category.name = DEFAULT_CATEGORY_NAMES[index];
            category.system = index == 0;
            category.sortOrder = index;
            database.categoryDao().insert(category);
        }
    }

    private Category ensureCategory(long planId, String name) {
        if (isBlank(name) || UNCATEGORIZED_NAME.equals(name.trim())) {
            Category uncategorized = database.categoryDao().findSystemCategory(planId);
            if (uncategorized == null) {
                throw new IllegalStateException("未找到未分类");
            }
            return uncategorized;
        }
        String normalized = name.trim();
        Category category = database.categoryDao().findByName(planId, normalized);
        if (category != null) {
            return category;
        }
        Category created = new Category();
        created.planId = planId;
        created.name = normalized;
        created.system = false;
        created.sortOrder = database.categoryDao().countByPlan(planId);
        created.id = database.categoryDao().insert(created);
        return created;
    }

    private boolean isInitialEmptyPlan() {
        if (database.planDao().count() != 1) {
            return false;
        }
        Plan plan = database.planDao().findByName("方案一");
        return plan != null && database.recipeDao().countByPlan(plan.id) == 0;
    }

    private String remapImage(String source, Map<String, String> imageNames) {
        return isBlank(source) ? null : imageNames.get(source);
    }

    private ImportPreviewResult toPreview(String token, PreparedImport prepared) {
        ImportPreviewResult result = new ImportPreviewResult();
        result.previewToken = token;
        result.type = prepared.manifest.type;
        result.formatVersion = prepared.manifest.formatVersion;
        result.exportedAt = prepared.manifest.exportedAt;
        result.stats = new RecipePackageExporter.PackageStats();
        result.stats.planCount = "recipe".equals(prepared.manifest.type) ? 0 : prepared.data.plans.size();
        result.stats.categoryCount = "recipe".equals(prepared.manifest.type) ? 1 : 0;
        result.stats.recipeCount = 0;
        for (RecipePackageExporter.ExportPlan plan : prepared.data.plans) {
            result.stats.categoryCount += plan.categories.size();
            result.stats.recipeCount += plan.recipes.size();
        }
        result.stats.recipeCount += prepared.data.recipes.size();
        result.stats.imageCount = prepared.imageNames.size();
        result.recipeTitles = new ArrayList<>();
        for (RecipePackageExporter.ExportRecipe recipe : allRecipes(prepared.data)) {
            result.recipeTitles.add(recipe.title);
        }
        return result;
    }

    private List<RecipePackageExporter.ExportRecipe> allRecipes(RecipePackageExporter.PackageData data) {
        List<RecipePackageExporter.ExportRecipe> recipes = new ArrayList<>(data.recipes);
        for (RecipePackageExporter.ExportPlan plan : data.plans) {
            if (plan == null) {
                throw new IllegalArgumentException("导入包方案数据无效");
            }
            if (plan.categories == null) {
                plan.categories = new ArrayList<>();
            }
            if (plan.recipes == null) {
                plan.recipes = new ArrayList<>();
            }
            recipes.addAll(plan.recipes);
        }
        return recipes;
    }

    private Set<String> collectImageNames(RecipePackageExporter.PackageData data) {
        Set<String> names = new HashSet<>();
        for (RecipePackageExporter.ExportRecipe recipe : allRecipes(data)) {
            if (!isBlank(recipe.coverImage)) {
                names.add(recipe.coverImage);
            }
            for (RecipePackageExporter.ExportStep step : recipe.steps) {
                if (!isBlank(step.stepImage)) {
                    names.add(step.stepImage);
                }
            }
        }
        return names;
    }

    private <T> T readJson(File file, Class<T> type, String errorMessage) throws IOException {
        if (!file.isFile()) {
            throw new IOException(errorMessage);
        }
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) file.length()];
            int offset = 0;
            while (offset < bytes.length) {
                int count = input.read(bytes, offset, bytes.length - offset);
                if (count < 0) {
                    break;
                }
                offset += count;
            }
            T value = gson.fromJson(new String(bytes, 0, offset, StandardCharsets.UTF_8), type);
            if (value == null) {
                throw new IOException(errorMessage);
            }
            return value;
        } catch (Exception exception) {
            throw new IOException(errorMessage, exception);
        }
    }

    private boolean isSupportedType(String type) {
        return "recipe".equals(type) || "plan".equals(type) || "backup".equals(type);
    }

    private boolean isSafeEntryName(String name) {
        if (name == null || name.length() == 0 || name.startsWith("/") || name.contains("\\") || name.contains("..")) {
            return false;
        }
        if ("manifest.json".equals(name) || "data.json".equals(name) || "images".equals(name) || "images/".equals(name)) {
            return true;
        }
        return name.startsWith("images/") && isSafeImageName(name.substring("images/".length()));
    }

    private boolean isSafeImageName(String name) {
        return name != null && name.equals(name.trim()) && name.length() > 0
                && !name.contains("/") && !name.contains("\\") && !name.contains("..");
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().length() == 0;
    }

    private long directorySize(File directory) {
        if (!directory.exists()) {
            return 0L;
        }
        if (directory.isFile()) {
            return directory.length();
        }
        long size = 0L;
        File[] children = directory.listFiles();
        if (children != null) {
            for (File child : children) {
                size += directorySize(child);
            }
        }
        return size;
    }

    private void copyFile(File source, File target) throws IOException {
        try (BufferedInputStream input = new BufferedInputStream(new FileInputStream(source));
             BufferedOutputStream output = new BufferedOutputStream(new FileOutputStream(target))) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
        }
    }

    private void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        file.delete();
    }

    private static class PreparedImport {
        File temporaryDir;
        RecipePackageExporter.PackageManifest manifest;
        RecipePackageExporter.PackageData data;
        Set<String> imageNames;
    }

    public static class ImportPreviewResult {
        public String previewToken;
        public String type;
        public int formatVersion;
        public long exportedAt;
        public RecipePackageExporter.PackageStats stats;
        public List<String> recipeTitles;
    }

    public static class ImportCommitResult {
        public long planId;
        public long recipeId;
        public int importedPlanCount;
        public int importedRecipeCount;
    }
}
