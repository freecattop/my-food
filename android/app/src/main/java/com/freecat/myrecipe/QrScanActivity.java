package com.freecat.myrecipe;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.ResultPoint;
import com.journeyapps.barcodescanner.BarcodeCallback;
import com.journeyapps.barcodescanner.BarcodeResult;
import com.journeyapps.barcodescanner.DecoratedBarcodeView;
import com.journeyapps.barcodescanner.DefaultDecoderFactory;

import java.util.Collections;

public class QrScanActivity extends Activity {
    public static final String EXTRA_QR_TEXT = "qrText";
    private DecoratedBarcodeView scannerView;
    private boolean delivered;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        scannerView = new DecoratedBarcodeView(this);
        scannerView.getBarcodeView().setDecoderFactory(new DefaultDecoderFactory(
                Collections.singletonList(BarcodeFormat.QR_CODE)));
        FrameLayout root = new FrameLayout(this);
        root.addView(scannerView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(createTopBar(), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(64),
                Gravity.TOP));
        setContentView(root);
        scannerView.decodeSingle(new BarcodeCallback() {
            @Override
            public void barcodeResult(BarcodeResult result) {
                handleResult(result == null ? null : result.getText());
            }

            @Override
            public void possibleResultPoints(java.util.List<ResultPoint> resultPoints) {
            }
        });
    }

    private View createTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), 0, dp(16), 0);
        bar.setBackgroundColor(Color.argb(220, 255, 255, 255));

        ImageButton closeButton = new ImageButton(this);
        closeButton.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        closeButton.setBackgroundColor(Color.TRANSPARENT);
        closeButton.setContentDescription("关闭扫码");
        closeButton.setOnClickListener(view -> finish());
        bar.addView(closeButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        TextView hint = new TextView(this);
        hint.setText("将《蓝味食笺》菜谱二维码放入框内即可自动识别");
        hint.setTextColor(Color.rgb(44, 51, 56));
        hint.setTextSize(14);
        hint.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(hint, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        return bar;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void handleResult(String value) {
        if (delivered) {
            return;
        }
        if (value == null || !value.startsWith("MYRECIPEQR1:")) {
            Toast.makeText(this, "请扫描蓝味食笺菜谱二维码", Toast.LENGTH_SHORT).show();
            scannerView.decodeSingle(new BarcodeCallback() {
                @Override
                public void barcodeResult(BarcodeResult result) {
                    handleResult(result == null ? null : result.getText());
                }

                @Override
                public void possibleResultPoints(java.util.List<ResultPoint> resultPoints) {
                }
            });
            return;
        }
        delivered = true;
        Intent intent = new Intent();
        intent.putExtra(EXTRA_QR_TEXT, value);
        setResult(RESULT_OK, intent);
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        scannerView.resume();
    }

    @Override
    protected void onPause() {
        scannerView.pause();
        super.onPause();
    }
}
