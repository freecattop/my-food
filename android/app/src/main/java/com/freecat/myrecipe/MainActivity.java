package com.freecat.myrecipe;

import android.annotation.SuppressLint;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.Nullable;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.appcompat.app.AppCompatActivity;
import androidx.webkit.WebViewAssetLoader;

import com.freecat.myrecipe.bridge.AndroidBridge;
import com.freecat.myrecipe.data.PlanRepository;
import com.freecat.myrecipe.data.RecipeRepository;
import com.freecat.myrecipe.data.CookingRepository;
import com.freecat.myrecipe.timer.RecipeTimerManager;

import java.io.File;

public class MainActivity extends AppCompatActivity {
    public static final String EXTRA_OPEN_COOKING = "openCooking";
    private static final String PENDING_IMAGE_CALLBACK_ID = "pendingImageCallbackId";
    private WebView webView;
    private AndroidBridge androidBridge;
    private ActivityResultLauncher<PickVisualMediaRequest> imagePickerLauncher;
    private ActivityResultLauncher<String> notificationPermissionLauncher;
    private String pendingImageCallbackId;
    private boolean pendingOpenCooking;
    private boolean keepScreenOnRequested;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        imagePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.PickVisualMedia(),
                this::onImageSelected);
        notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (!granted) {
                        new RecipeTimerManager(this).openNotificationSettings();
                    }
                });
        pendingImageCallbackId = savedInstanceState == null
                ? null
                : savedInstanceState.getString(PENDING_IMAGE_CALLBACK_ID);
        pendingOpenCooking = getIntent().getBooleanExtra(EXTRA_OPEN_COOKING, false);
        webView = new WebView(this);
        setContentView(webView);
        ViewCompat.setOnApplyWindowInsetsListener(webView, (view, windowInsets) -> {
            androidx.core.graphics.Insets systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(webView);
        configureWebView();
        new Thread(() -> new RecipeTimerManager(this).restoreOnAppStart()).start();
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

            @Override
            public void onPageFinished(WebView view, String url) {
                openCookingPageIfNeeded();
            }
        });
        RecipeRepository recipeRepository = new RecipeRepository(this);
        RecipeTimerManager timerManager = new RecipeTimerManager(this);
        androidBridge = new AndroidBridge(
                webView,
                new PlanRepository(this),
                recipeRepository,
                new CookingRepository(this, recipeRepository, timerManager),
                timerManager,
                this::pickImage,
                new AndroidBridge.UiActions() {
                    @Override
                    public void setKeepScreenOn(boolean enable) {
                        MainActivity.this.setKeepScreenOn(enable);
                    }

                    @Override
                    public void requestTimerPermissions() {
                        MainActivity.this.requestTimerPermissions();
                    }
                });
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
            imagePickerLauncher.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build());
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
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(PENDING_IMAGE_CALLBACK_ID, pendingImageCallbackId);
    }

    public void setKeepScreenOn(boolean enable) {
        keepScreenOnRequested = enable;
        runOnUiThread(() -> {
            if (enable) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        });
    }

    @Override
    protected void onPause() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (keepScreenOnRequested) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void requestTimerPermissions() {
        runOnUiThread(() -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                RecipeTimerManager timerManager = new RecipeTimerManager(this);
                if (!timerManager.getPermissionState().exactAlarmGranted) {
                    Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                    startActivity(intent);
                }
            }
        });
    }

    private void openCookingPageIfNeeded() {
        if (!pendingOpenCooking || webView == null) {
            return;
        }
        pendingOpenCooking = false;
        webView.evaluateJavascript("window.location.hash='#/cooking';", null);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra(EXTRA_OPEN_COOKING, false)) {
            pendingOpenCooking = true;
            openCookingPageIfNeeded();
        }
    }

    @Override
    protected void onDestroy() {
        setKeepScreenOn(false);
        if (androidBridge != null) {
            androidBridge.close();
        }
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }
}
