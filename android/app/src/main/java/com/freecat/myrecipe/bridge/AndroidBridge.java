package com.freecat.myrecipe.bridge;

import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import com.freecat.myrecipe.data.PlanRepository;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AndroidBridge {
    private final WebView webView;
    private final PlanRepository repository;
    private final Gson gson;
    private final ExecutorService executor;

    public AndroidBridge(WebView webView, PlanRepository repository) {
        this.webView = webView;
        this.repository = repository;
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

    private interface BridgeWork {
        Object run();
    }
}
