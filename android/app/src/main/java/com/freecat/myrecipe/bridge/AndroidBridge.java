package com.freecat.myrecipe.bridge;

import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import com.freecat.myrecipe.data.PlanRepository;
import com.freecat.myrecipe.data.CookingRepository;
import com.freecat.myrecipe.data.FridgeMenuRepository;
import com.freecat.myrecipe.data.RecipeRepository;
import com.freecat.myrecipe.license.LicenseManager;
import com.freecat.myrecipe.timer.RecipeTimerManager;
import com.freecat.myrecipe.transfer.RecipePackageExporter;
import com.freecat.myrecipe.transfer.RecipePackageImporter;
import com.freecat.myrecipe.transfer.RecipeQrCodec;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.io.File;

public class AndroidBridge {
    private final WebView webView;
    private final PlanRepository repository;
    private final RecipeRepository recipeRepository;
    private final FridgeMenuRepository fridgeMenuRepository;
    private final CookingRepository cookingRepository;
    private final RecipeTimerManager timerManager;
    private final ImagePicker imagePicker;
    private final UiActions uiActions;
    private final RecipePackageExporter packageExporter;
    private final RecipePackageImporter packageImporter;
    private final RecipeQrCodec qrCodec;
    private final LicenseManager licenseManager;
    private Uri pendingImportUri;
    private final Gson gson;
    private final ExecutorService executor;

    public AndroidBridge(WebView webView, PlanRepository repository,
                         RecipeRepository recipeRepository, CookingRepository cookingRepository,
                         RecipeTimerManager timerManager, ImagePicker imagePicker, UiActions uiActions) {
        this.webView = webView;
        this.repository = repository;
        this.recipeRepository = recipeRepository;
        this.fridgeMenuRepository = new FridgeMenuRepository(webView.getContext());
        this.cookingRepository = cookingRepository;
        this.timerManager = timerManager;
        this.imagePicker = imagePicker;
        this.uiActions = uiActions;
        this.packageExporter = new RecipePackageExporter(webView.getContext());
        this.packageImporter = new RecipePackageImporter(webView.getContext());
        this.qrCodec = new RecipeQrCodec();
        this.licenseManager = new LicenseManager(webView.getContext());
        this.gson = new Gson();
        this.executor = Executors.newSingleThreadExecutor();
    }

    @JavascriptInterface
    public void getBootstrapState(String ignoredRequestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return repository.getBootstrapState();
            }
        });
    }

    @JavascriptInterface
    public void getLicenseState(String ignoredRequestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return licenseManager.getLicenseState();
            }
        });
    }

    @JavascriptInterface
    public void activateLicense(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                LicenseActivationRequest request = parseRequest(requestJson, LicenseActivationRequest.class, "激活码无效");
                return licenseManager.activate(request.code);
            }
        });
    }

    @JavascriptInterface
    public void createPlan(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return repository.createPlan(requiredString(requestJson, "name"));
            }
        });
    }

    @JavascriptInterface
    public void renamePlan(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                repository.renamePlan(requiredLong(requestJson, "planId"), requiredString(requestJson, "name"));
                return repository.getBootstrapState();
            }
        });
    }

    @JavascriptInterface
    public void selectPlan(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                repository.selectPlan(requiredLong(requestJson, "planId"));
                return repository.getBootstrapState();
            }
        });
    }

    @JavascriptInterface
    public void deletePlan(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                repository.deletePlan(requiredLong(requestJson, "planId"));
                return repository.getBootstrapState();
            }
        });
    }

    @JavascriptInterface
    public void clearPlan(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                repository.clearPlan(requiredLong(requestJson, "planId"));
                return repository.getBootstrapState();
            }
        });
    }

    @JavascriptInterface
    public void createCategory(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return repository.createCategory(requiredLong(requestJson, "planId"), requiredString(requestJson, "name"));
            }
        });
    }

    @JavascriptInterface
    public void renameCategory(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                repository.renameCategory(requiredLong(requestJson, "categoryId"), requiredString(requestJson, "name"));
                return repository.getBootstrapState();
            }
        });
    }

    @JavascriptInterface
    public void deleteCategory(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                repository.deleteCategory(requiredLong(requestJson, "categoryId"));
                return repository.getBootstrapState();
            }
        });
    }

    @JavascriptInterface
    public void getPlanRecipeCount(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return repository.getPlanRecipeCount(requiredLong(requestJson, "planId"));
            }
        });
    }

    @JavascriptInterface
    public void getPlanImpact(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return repository.getPlanImpact(requiredLong(requestJson, "planId"));
            }
        });
    }

    @JavascriptInterface
    public void getCategoryRecipeCount(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return repository.getCategoryRecipeCount(requiredLong(requestJson, "categoryId"));
            }
        });
    }

    @JavascriptInterface
    public void getRecipeDetail(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return recipeRepository.getRecipeDetail(requiredLong(requestJson, "recipeId"));
            }
        });
    }

    @JavascriptInterface
    public void saveRecipe(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                RecipeRepository.SaveRecipeRequest request;
                try {
                    request = gson.fromJson(requestJson, RecipeRepository.SaveRecipeRequest.class);
                } catch (Exception exception) {
                    throw new IllegalArgumentException("菜谱数据无效");
                }
                return recipeRepository.saveRecipe(request);
            }
        });
    }

    @JavascriptInterface
    public void deleteRecipe(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                recipeRepository.deleteRecipe(requiredLong(requestJson, "recipeId"));
                return repository.getBootstrapState();
            }
        });
    }

    @JavascriptInterface
    public void searchRecipes(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return recipeRepository.searchRecipes(
                        requiredLong(requestJson, "planId"),
                        optionalLong(requestJson, "categoryId"),
                        optionalString(requestJson, "keyword"));
            }
        });
    }

    @JavascriptInterface
    public void listFridgeItems(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return fridgeMenuRepository.listFridgeItems(requiredLong(requestJson, "planId"));
            }
        });
    }

    @JavascriptInterface
    public void saveFridgeItem(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                FridgeMenuRepository.SaveFridgeItemRequest request = parseRequest(
                        requestJson, FridgeMenuRepository.SaveFridgeItemRequest.class, "库存食材数据无效");
                return fridgeMenuRepository.saveFridgeItem(request);
            }
        });
    }

    @JavascriptInterface
    public void deleteFridgeItem(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                fridgeMenuRepository.deleteFridgeItem(requiredLong(requestJson, "id"));
                return true;
            }
        });
    }

    @JavascriptInterface
    public void deleteFridgeItems(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                DeleteFridgeItemsRequest request = parseRequest(
                        requestJson, DeleteFridgeItemsRequest.class, "批量删除数据无效");
                fridgeMenuRepository.deleteFridgeItems(request.ids);
                return true;
            }
        });
    }

    @JavascriptInterface
    public void getFridgeRecommendations(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return fridgeMenuRepository.getFridgeRecommendations(requiredLong(requestJson, "planId"));
            }
        });
    }

    @JavascriptInterface
    public void drawBlindBox(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                BlindBoxRequest request = parseRequest(requestJson, BlindBoxRequest.class, "盲盒条件无效");
                return fridgeMenuRepository.drawBlindBox(request.planId, request.maxCookTimeMinutes,
                        request.preferFridge, request.excludeRecipeId);
            }
        });
    }

    @JavascriptInterface
    public void generateBanquetMenu(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                BanquetRequest request = parseRequest(requestJson, BanquetRequest.class, "聚餐条件无效");
                return fridgeMenuRepository.generateBanquetMenu(request.planId, request.guestCount,
                        request.tasteTags, request.preferFridge);
            }
        });
    }

    @JavascriptInterface
    public void pickAndCompressImage(String ignoredRequestJson, String callbackId) {
        imagePicker.pick(callbackId);
    }

    @JavascriptInterface
    public void exportRecipe(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() throws Exception {
                RecipePackageExporter.ExportResult result = packageExporter.exportRecipe(requiredLong(requestJson, "recipeId"));
                uiActions.sharePackage(result.file);
                return new ExportResponse(result);
            }
        });
    }

    @JavascriptInterface
    public void exportPlan(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() throws Exception {
                RecipePackageExporter.ExportResult result = packageExporter.exportPlan(requiredLong(requestJson, "planId"), false);
                uiActions.sharePackage(result.file);
                return new ExportResponse(result);
            }
        });
    }

    @JavascriptInterface
    public void exportAllBackup(String ignoredRequestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() throws Exception {
                RecipePackageExporter.ExportResult result = packageExporter.exportAllBackup();
                uiActions.sharePackage(result.file);
                return new ExportResponse(result);
            }
        });
    }

    @JavascriptInterface
    public void generateRecipeQrCode(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() throws Exception {
                RecipePackageExporter.ExportRecipe recipe = packageExporter.getRecipeForQr(
                        requiredLong(requestJson, "recipeId"));
                String content = qrCodec.encode(recipe);
                QrCodeResult result = new QrCodeResult();
                result.title = recipe.title;
                result.dataUrl = qrCodec.generatePngDataUrl(content);
                return result;
            }
        });
    }

    @JavascriptInterface
    public void scanRecipeQrCode(String ignoredRequestJson, String callbackId) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                if (cookingRepository.getCookingState().session != null) {
                    deliver(callbackId, false, "正在制作菜谱中，请先结束制作后再导入");
                    return;
                }
                uiActions.scanRecipeQrCode(callbackId);
            }
        });
    }

    @JavascriptInterface
    public void pickImportFile(String ignoredRequestJson, String callbackId) {
        uiActions.pickImportFile(callbackId);
    }

    @JavascriptInterface
    public void prepareImportFromPendingUri(String ignoredRequestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() throws Exception {
                Uri uri = pendingImportUri;
                if (uri == null) {
                    throw new IllegalArgumentException("未选择导入文件");
                }
                return packageImporter.prepareImport(uri);
            }
        });
    }

    @JavascriptInterface
    public void commitImport(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() throws Exception {
                ImportRequest request = parseRequest(requestJson, ImportRequest.class, "导入请求无效");
                return packageImporter.commitImport(request.previewToken, request.targetPlanId, request.customTitle);
            }
        });
    }

    @JavascriptInterface
    public void discardImportPreview(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                packageImporter.discardImportPreview(requiredString(requestJson, "previewToken"));
                return true;
            }
        });
    }

    public void setPendingImportUri(Uri uri) {
        pendingImportUri = uri;
    }

    public void completeImportSelection(String callbackId, Uri uri) {
        pendingImportUri = uri;
        if (uri == null) {
            deliver(callbackId, true, ImagePickResult.cancelled());
        } else {
            deliver(callbackId, true, true);
        }
    }

    public void completeQrScan(final String callbackId, final String qrText, final String failureMessage) {
        if (failureMessage != null) {
            deliver(callbackId, false, failureMessage);
            return;
        }
        if (qrText == null || qrText.length() == 0) {
            deliver(callbackId, false, "未识别到菜谱二维码");
            return;
        }
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() throws Exception {
                return packageImporter.prepareQrImport(qrCodec.decode(qrText));
            }
        });
    }

    @JavascriptInterface
    public void getCookingState(String ignoredRequestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return cookingRepository.getCookingState();
            }
        });
    }

    @JavascriptInterface
    public void startCooking(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return cookingRepository.startCooking(
                        requiredLong(requestJson, "recipeId"),
                        optionalBoolean(requestJson, "replaceExisting"));
            }
        });
    }

    @JavascriptInterface
    public void updateCookingProgress(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                CookingProgressRequest request = parseRequest(requestJson, CookingProgressRequest.class, "制作进度数据无效");
                return cookingRepository.updateCookingProgress(request.checkedIngredientIds, request.completedStepIds);
            }
        });
    }

    @JavascriptInterface
    public void finishCooking(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                FinishCookingRequest request = parseRequest(requestJson, FinishCookingRequest.class, "结束制作数据无效");
                return cookingRepository.finishCooking(request.recordCount == null || request.recordCount, request.reviewNote);
            }
        });
    }

    @JavascriptInterface
    public void recordManualCook(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                ManualCookRequest request = parseRequest(requestJson, ManualCookRequest.class, "下厨记录数据无效");
                if (request.recipeId <= 0) throw new IllegalArgumentException("菜谱不存在");
                return cookingRepository.recordManualCook(request.recipeId, request.reviewNote);
            }
        });
    }

    @JavascriptInterface
    public void getRecipeCookingLogs(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return cookingRepository.getRecipeCookingLogs(requiredLong(requestJson, "recipeId"));
            }
        });
    }

    @JavascriptInterface
    public void getCookingStats(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return cookingRepository.getCookingStats(requiredLong(requestJson, "planId"));
            }
        });
    }

    @JavascriptInterface
    public void startTimer(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                CookingRepository.TimerStartRequest request = parseRequest(
                        requestJson, CookingRepository.TimerStartRequest.class, "计时数据无效");
                return cookingRepository.startTimer(request);
            }
        });
    }

    @JavascriptInterface
    public void startStandaloneTimer(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                return cookingRepository.startStandaloneTimer(
                        requiredLong(requestJson, "durationSeconds"),
                        optionalString(requestJson, "label"));
            }
        });
    }

    @JavascriptInterface
    public void pauseTimer(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                int timerId = (int) optionalLong(requestJson, "timerId");
                return cookingRepository.pauseTimer(timerId);
            }
        });
    }

    @JavascriptInterface
    public void resumeTimer(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                int timerId = (int) optionalLong(requestJson, "timerId");
                return cookingRepository.resumeTimer(timerId);
            }
        });
    }

    @JavascriptInterface
    public void cancelTimer(final String requestJson, String callbackId) {
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() {
                int timerId = (int) optionalLong(requestJson, "timerId");
                return cookingRepository.cancelTimer(timerId);
            }
        });
    }

    @JavascriptInterface
    public void speakText(final String requestJson, String callbackId) {
        try {
            SpeakRequest request = parseRequest(requestJson, SpeakRequest.class, "语音参数无效");
            float rate = request.rate == null ? 1.0f : request.rate;
            uiActions.speakText(request.text, rate);
            deliver(callbackId, true, true);
        } catch (Exception exception) {
            deliver(callbackId, false, exception.getMessage());
        }
    }

    @JavascriptInterface
    public void stopSpeech(String ignoredRequestJson, String callbackId) {
        uiActions.stopSpeech();
        deliver(callbackId, true, true);
    }

    @JavascriptInterface
    public void setVolumeKeyNavEnabled(final String requestJson, String callbackId) {
        boolean enabled = optionalBoolean(requestJson, "enabled");
        uiActions.setVolumeKeyNavEnabled(enabled);
        deliver(callbackId, true, enabled);
    }

    @JavascriptInterface
    public void setKeepScreenOn(final String requestJson, String callbackId) {
        boolean enabled = optionalBoolean(requestJson, "enabled");
        uiActions.setKeepScreenOn(enabled);
        deliver(callbackId, true, true);
    }

    @JavascriptInterface
    public void requestTimerPermissions(String ignoredRequestJson, String callbackId) {
        uiActions.requestTimerPermissions();
        deliver(callbackId, true, timerManager.getPermissionState());
    }

    public void completeImageSelection(final String callbackId, final Uri uri, final String failureMessage) {
        if (failureMessage != null) {
            deliver(callbackId, false, failureMessage);
            return;
        }
        if (uri == null) {
            deliver(callbackId, true, ImagePickResult.cancelled());
            return;
        }
        execute(callbackId, new BridgeWork() {
            @Override
            public Object run() throws Exception {
                return new com.freecat.myrecipe.util.ImageStorageHelper(webView.getContext()).store(uri);
            }
        });
    }

    public void close() {
        executor.shutdownNow();
    }

    private void execute(final String callbackId, final BridgeWork work) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    deliver(callbackId, true, work.run());
                } catch (Exception exception) {
                    deliver(callbackId, false, exception.getMessage() == null ? "操作失败" : exception.getMessage());
                }
            }
        });
    }

    private void deliver(final String callbackId, final boolean success, final Object data) {
        final JsonObject payload = new JsonObject();
        payload.addProperty("success", success);
        payload.add("data", gson.toJsonTree(data));
        final String script = "window.AndroidBridgeClient&&window.AndroidBridgeClient.resolve("
                + gson.toJson(callbackId) + "," + gson.toJson(payload) + ");";
        webView.post(new Runnable() {
            @Override
            public void run() {
                webView.evaluateJavascript(script, null);
            }
        });
    }

    private JsonObject request(String requestJson) {
        try {
            return JsonParser.parseString(requestJson).getAsJsonObject();
        } catch (Exception exception) {
            throw new IllegalArgumentException("请求参数无效");
        }
    }

    private String requiredString(String requestJson, String key) {
        JsonObject request = request(requestJson);
        if (!request.has(key) || request.get(key).isJsonNull()) {
            throw new IllegalArgumentException("缺少" + key);
        }
        return request.get(key).getAsString();
    }

    private long requiredLong(String requestJson, String key) {
        JsonObject request = request(requestJson);
        if (!request.has(key) || request.get(key).isJsonNull()) {
            throw new IllegalArgumentException("缺少" + key);
        }
        return request.get(key).getAsLong();
    }

    private long optionalLong(String requestJson, String key) {
        JsonObject request = request(requestJson);
        if (!request.has(key) || request.get(key).isJsonNull()) {
            return 0L;
        }
        return request.get(key).getAsLong();
    }

    private String optionalString(String requestJson, String key) {
        JsonObject request = request(requestJson);
        if (!request.has(key) || request.get(key).isJsonNull()) {
            return "";
        }
        return request.get(key).getAsString();
    }

    private boolean optionalBoolean(String requestJson, String key) {
        JsonObject request = request(requestJson);
        return request.has(key) && !request.get(key).isJsonNull() && request.get(key).getAsBoolean();
    }

    private <T> T parseRequest(String requestJson, Class<T> type, String errorMessage) {
        try {
            T request = gson.fromJson(requestJson, type);
            if (request == null) {
                throw new IllegalArgumentException(errorMessage);
            }
            return request;
        } catch (Exception exception) {
            throw new IllegalArgumentException(errorMessage);
        }
    }

    private interface BridgeWork {
        Object run() throws Exception;
    }

    public interface ImagePicker {
        void pick(String callbackId);
    }

    public interface UiActions {
        void setKeepScreenOn(boolean enable);

        void requestTimerPermissions();

        void sharePackage(File file);

        void pickImportFile(String callbackId);

        void scanRecipeQrCode(String callbackId);

        void speakText(String text, float rate);

        void stopSpeech();

        void setVolumeKeyNavEnabled(boolean enabled);
    }

    public static class CookingProgressRequest {
        public java.util.List<Long> checkedIngredientIds;
        public java.util.List<Long> completedStepIds;
    }

    public static class FinishCookingRequest {
        public Boolean recordCount;
        public String reviewNote;
    }

    public static class ManualCookRequest {
        public long recipeId;
        public String reviewNote;
    }

    public static class BlindBoxRequest {
        public long planId;
        public int maxCookTimeMinutes;
        public boolean preferFridge;
        public long excludeRecipeId;
    }

    public static class BanquetRequest {
        public long planId;
        public int guestCount;
        public java.util.List<String> tasteTags;
        public boolean preferFridge;
    }

    public static class DeleteFridgeItemsRequest {
        public java.util.List<Long> ids;
    }

    public static class ImportRequest {
        public String previewToken;
        public long targetPlanId;
        public String customTitle;
    }

    public static class LicenseActivationRequest {
        public String code;
    }

    public static class SpeakRequest {
        public String text;
        public Float rate;
    }

    public static class ExportResponse {
        public String fileName;
        public RecipePackageExporter.PackageStats stats;

        ExportResponse(RecipePackageExporter.ExportResult result) {
            fileName = result.fileName;
            stats = result.stats;
        }
    }

    public static class ImagePickResult {
        public boolean cancelled;

        public static ImagePickResult cancelled() {
            ImagePickResult result = new ImagePickResult();
            result.cancelled = true;
            return result;
        }
    }

    public static class QrCodeResult {
        public String title;
        public String dataUrl;
    }
}
