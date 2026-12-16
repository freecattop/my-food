package com.freecat.myrecipe;

import android.annotation.SuppressLint;
import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.appcompat.app.AppCompatActivity;
import androidx.webkit.WebViewAssetLoader;

import com.freecat.myrecipe.bridge.AndroidBridge;
import com.freecat.myrecipe.data.PlanRepository;
import com.freecat.myrecipe.data.RecipeRepository;
import com.freecat.myrecipe.data.CookingRepository;
import com.freecat.myrecipe.timer.RecipeTimerManager;
import com.freecat.myrecipe.voice.CookingVoiceSpeaker;

import java.io.File;

public class MainActivity extends AppCompatActivity {
    public static final String EXTRA_OPEN_COOKING = "openCooking";
    private static final String PENDING_IMAGE_CALLBACK_ID = "pendingImageCallbackId";
    private static final String PENDING_IMPORT_CALLBACK_ID = "pendingImportCallbackId";
    private static final String PENDING_IMPORT_URI = "pendingImportUri";
    private static final String PENDING_QR_CALLBACK_ID = "pendingQrCallbackId";
    private WebView webView;
    private AndroidBridge androidBridge;
    private ActivityResultLauncher<PickVisualMediaRequest> imagePickerLauncher;
    private ActivityResultLauncher<String> notificationPermissionLauncher;
    private ActivityResultLauncher<String[]> importFilePickerLauncher;
    private ActivityResultLauncher<String> cameraPermissionLauncher;
    private ActivityResultLauncher<Intent> qrScanLauncher;
    private String pendingImageCallbackId;
    private String pendingImportCallbackId;
    private Uri pendingImportUri;
    private String pendingQrCallbackId;
    private boolean pendingOpenCooking;
    private boolean pendingOpenImport;
    private boolean keepScreenOnRequested;
    private volatile boolean volumeKeyNavEnabled;
    private CookingVoiceSpeaker voiceSpeaker;
    private boolean handlingSystemBack;
    private boolean exitConfirmationVisible;
    private OnBackPressedCallback systemBackCallback;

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
        importFilePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                this::onImportFileSelected);
        cameraPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                this::onCameraPermissionResult);
        qrScanLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                this::onQrScanResult);
        pendingImageCallbackId = savedInstanceState == null
                ? null
                : savedInstanceState.getString(PENDING_IMAGE_CALLBACK_ID);
        pendingImportCallbackId = savedInstanceState == null
                ? null
                : savedInstanceState.getString(PENDING_IMPORT_CALLBACK_ID);
        pendingQrCallbackId = savedInstanceState == null
                ? null
                : savedInstanceState.getString(PENDING_QR_CALLBACK_ID);
        String restoredImportUri = savedInstanceState == null
                ? null
                : savedInstanceState.getString(PENDING_IMPORT_URI);
        if (restoredImportUri != null) {
            pendingImportUri = Uri.parse(restoredImportUri);
            pendingOpenImport = true;
        }
        pendingOpenCooking = getIntent().getBooleanExtra(EXTRA_OPEN_COOKING, false);
        receiveExternalImport(getIntent());
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        webView = new WebView(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            androidx.core.graphics.Insets insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(insets.left, insets.top, insets.right, 0);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);
        configureWebView();
        voiceSpeaker = new CookingVoiceSpeaker(this);
        new Thread(() -> new RecipeTimerManager(this).restoreOnAppStart()).start();
        systemBackCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView == null || handlingSystemBack) {
                    return;
                }
                handlingSystemBack = true;
                webView.evaluateJavascript(
                        "(function(){var timerClose=document.querySelector('.timer-popup .timer-sheet-header button');"
                                + "if(timerClose&&timerClose.offsetParent!==null){timerClose.click();return true;}"
                                + "var hash=window.location.hash||'#/';"
                                + "if(hash!=='#/'&&hash!=='#'){"
                                + "if(window.history.length>1){window.history.back();}"
                                + "else{window.location.hash='#/';}return true;}return false;})()",
                        result -> {
                            handlingSystemBack = false;
                            if (!"true".equals(result)) {
                                finishFromSystemBack();
                            }
                        });
            }
        };
        getOnBackPressedDispatcher().addCallback(this, systemBackCallback);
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
                openImportPageIfNeeded();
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

                    @Override
                    public void sharePackage(File file) {
                        MainActivity.this.sharePackage(file);
                    }

                    @Override
                    public void pickImportFile(String callbackId) {
                        MainActivity.this.pickImportFile(callbackId);
                    }

                    @Override
                    public void scanRecipeQrCode(String callbackId) {
                        MainActivity.this.scanRecipeQrCode(callbackId);
                    }

                    @Override
                    public void speakText(String text, float rate) {
                        if (voiceSpeaker != null) {
                            voiceSpeaker.speak(text, rate);
                        }
                    }

                    @Override
                    public void stopSpeech() {
                        if (voiceSpeaker != null) {
                            voiceSpeaker.stop();
                        }
                    }

                    @Override
                    public void setVolumeKeyNavEnabled(boolean enabled) {
                        volumeKeyNavEnabled = enabled;
                    }
                });
        androidBridge.setPendingImportUri(pendingImportUri);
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

    private void pickImportFile(String callbackId) {
        runOnUiThread(() -> {
            if (pendingImportCallbackId != null) {
                androidBridge.completeImportSelection(callbackId, null);
                return;
            }
            pendingImportCallbackId = callbackId;
            importFilePickerLauncher.launch(new String[]{
                    "application/octet-stream", "application/zip", "application/x-myrecipe", "*/*"
            });
        });
    }

    private void onImportFileSelected(@Nullable Uri uri) {
        String callbackId = pendingImportCallbackId;
        pendingImportCallbackId = null;
        if (uri != null) {
            pendingImportUri = uri;
            pendingOpenImport = true;
        }
        if (androidBridge != null) {
            androidBridge.setPendingImportUri(uri);
            if (callbackId != null) {
                androidBridge.completeImportSelection(callbackId, uri);
            }
        }
        openImportPageIfNeeded();
    }

    private void scanRecipeQrCode(String callbackId) {
        runOnUiThread(() -> {
            if (pendingQrCallbackId != null) {
                androidBridge.completeQrScan(callbackId, null, "已有扫码请求");
                return;
            }
            pendingQrCallbackId = callbackId;
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED) {
                launchQrScanner();
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            }
        });
    }

    private void onCameraPermissionResult(boolean granted) {
        if (pendingQrCallbackId == null) {
            return;
        }
        if (granted) {
            launchQrScanner();
            return;
        }
        String callbackId = pendingQrCallbackId;
        pendingQrCallbackId = null;
        if (androidBridge != null) {
            androidBridge.completeQrScan(callbackId, null, "需要相机权限后才能扫描二维码");
        }
    }

    private void launchQrScanner() {
        qrScanLauncher.launch(new Intent(this, QrScanActivity.class));
    }

    private void onQrScanResult(androidx.activity.result.ActivityResult result) {
        String callbackId = pendingQrCallbackId;
        pendingQrCallbackId = null;
        if (callbackId == null || androidBridge == null) {
            return;
        }
        if (result.getResultCode() != RESULT_OK || result.getData() == null) {
            androidBridge.completeQrScan(callbackId, null, "已取消扫码");
            return;
        }
        androidBridge.completeQrScan(callbackId,
                result.getData().getStringExtra(QrScanActivity.EXTRA_QR_TEXT), null);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(PENDING_IMAGE_CALLBACK_ID, pendingImageCallbackId);
        outState.putString(PENDING_IMPORT_CALLBACK_ID, pendingImportCallbackId);
        outState.putString(PENDING_QR_CALLBACK_ID, pendingQrCallbackId);
        outState.putString(PENDING_IMPORT_URI, pendingImportUri == null ? null : pendingImportUri.toString());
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

    private void finishFromSystemBack() {
        if (exitConfirmationVisible || isFinishing()) {
            return;
        }
        exitConfirmationVisible = true;
        new AlertDialog.Builder(this)
                .setTitle("关闭蓝味食笺")
                .setMessage("确定要关闭应用吗？")
                .setNegativeButton("取消", (dialog, which) -> exitConfirmationVisible = false)
                .setPositiveButton("关闭", (dialog, which) -> {
                    exitConfirmationVisible = false;
                    finishAndRemoveTask();
                })
                .setOnCancelListener(dialog -> exitConfirmationVisible = false)
                .show();
    }

    private void openImportPageIfNeeded() {
        if (!pendingOpenImport || webView == null) {
            return;
        }
        pendingOpenImport = false;
        webView.evaluateJavascript("window.location.hash='#/import-preview';", null);
    }

    private void receiveExternalImport(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData() == null) {
            return;
        }
        Uri uri = intent.getData();
        if ("content".equals(uri.getScheme()) || "file".equals(uri.getScheme())) {
            pendingImportUri = uri;
            pendingOpenImport = true;
        }
    }

    private void sharePackage(File file) {
        runOnUiThread(() -> {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/octet-stream");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "分享菜谱包"));
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra(EXTRA_OPEN_COOKING, false)) {
            pendingOpenCooking = true;
            openCookingPageIfNeeded();
        }
        receiveExternalImport(intent);
        if (androidBridge != null) {
            androidBridge.setPendingImportUri(pendingImportUri);
        }
        openImportPageIfNeeded();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (volumeKeyNavEnabled && webView != null) {
            int keyCode = event.getKeyCode();
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    final String direction = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? "next" : "prev";
                    runOnUiThread(() -> {
                        if (webView != null) {
                            webView.evaluateJavascript(
                                    "window.dispatchEvent(new CustomEvent('cooking-volume-nav',{detail:{direction:'"
                                            + direction + "'}}));",
                                    null);
                        }
                    });
                }
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDestroy() {
        volumeKeyNavEnabled = false;
        setKeepScreenOn(false);
        if (voiceSpeaker != null) {
            voiceSpeaker.shutdown();
            voiceSpeaker = null;
        }
        if (androidBridge != null) {
            androidBridge.close();
        }
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }
}
