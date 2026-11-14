package com.freecat.myrecipe.bridge;

import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import com.freecat.myrecipe.data.PlanRepository;
import com.freecat.myrecipe.data.RecipeRepository;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AndroidBridge {
    private final WebView webView;
    private final PlanRepository repository;
    private final RecipeRepository recipeRepository;
    private final ImagePicker imagePicker;
    private final Gson gson;
    private final ExecutorService executor;

    public AndroidBridge(WebView webView, PlanRepository repository,
                         RecipeRepository recipeRepository, ImagePicker imagePicker) {
        this.webView = webView;
        this.repository = repository;
        this.recipeRepository = recipeRepository;
        this.imagePicker = imagePicker;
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
    public void pickAndCompressImage(String ignoredRequestJson, String callbackId) {
        imagePicker.pick(callbackId);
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

    private interface BridgeWork {
        Object run() throws Exception;
    }

    public interface ImagePicker {
        void pick(String callbackId);
    }

    public static class ImagePickResult {
        public boolean cancelled;

        public static ImagePickResult cancelled() {
            ImagePickResult result = new ImagePickResult();
            result.cancelled = true;
            return result;
        }
    }
}
