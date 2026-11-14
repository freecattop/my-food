package com.freecat.myrecipe;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.Nullable;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.webkit.WebViewAssetLoader;

import com.freecat.myrecipe.bridge.AndroidBridge;
import com.freecat.myrecipe.data.PlanRepository;
import com.freecat.myrecipe.data.RecipeRepository;

import java.io.File;

public class MainActivity extends AppCompatActivity {
    private WebView webView;
    private AndroidBridge androidBridge;
    private ActivityResultLauncher<String> imagePickerLauncher;
    private String pendingImageCallbackId;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        imagePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                this::onImageSelected);
        webView = new WebView(this);
        setContentView(webView);
        configureWebView();
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView != null && webView.canGoBack()) {
                    webView.goBack();
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void configureWebView() {
        final WebViewAssetLoader assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .addPathHandler("/images/", new WebViewAssetLoader.InternalStoragePathHandler(this, new File(getFilesDir(), "images")))
                .build();
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(false);
        webView.getSettings().setAllowFileAccess(false);
        webView.getSettings().setAllowContentAccess(false);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }
        });
        androidBridge = new AndroidBridge(
                webView,
                new PlanRepository(this),
                new RecipeRepository(this),
                this::pickImage);
        webView.addJavascriptInterface(androidBridge, "AndroidBridge");
        webView.loadUrl("https://appassets.androidplatform.net/assets/web/index.html");
    }

    private void pickImage(String callbackId) {
        runOnUiThread(() -> {
            if (pendingImageCallbackId != null) {
                androidBridge.completeImageSelection(callbackId, null, "已有图片选择请求");
                return;
            }
            pendingImageCallbackId = callbackId;
            imagePickerLauncher.launch("image/*");
        });
    }

    private void onImageSelected(@Nullable Uri uri) {
        String callbackId = pendingImageCallbackId;
        pendingImageCallbackId = null;
        if (callbackId == null || androidBridge == null) {
            return;
        }
        androidBridge.completeImageSelection(callbackId, uri, null);
    }

    @Override
    protected void onDestroy() {
        if (androidBridge != null) {
            androidBridge.close();
        }
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }
}
