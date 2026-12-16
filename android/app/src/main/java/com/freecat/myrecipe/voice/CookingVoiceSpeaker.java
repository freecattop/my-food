package com.freecat.myrecipe.voice;

import android.content.Context;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

/**
 * 离线语音播报辅助类，封装系统 TextToSpeech，实现做菜时免触朗读。
 */
public final class CookingVoiceSpeaker implements TextToSpeech.OnInitListener {
    private final TextToSpeech tts;
    private boolean initialized;
    private boolean shutdownRequested;
    private String pendingText;
    private float pendingRate = 1.0f;

    public CookingVoiceSpeaker(Context context) {
        tts = new TextToSpeech(context.getApplicationContext(), this);
    }

    @Override
    public synchronized void onInit(int status) {
        if (shutdownRequested) {
            return;
        }
        if (status != TextToSpeech.SUCCESS) {
            initialized = false;
            pendingText = null;
            return;
        }
        int result = tts.setLanguage(Locale.SIMPLIFIED_CHINESE);
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            result = tts.setLanguage(Locale.CHINESE);
        }
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.getDefault());
        }
        initialized = true;
        if (pendingText != null && pendingText.length() > 0) {
            String text = pendingText;
            float rate = pendingRate;
            pendingText = null;
            speakNow(text, rate);
        }
    }

    public synchronized boolean speak(String text, float rate) {
        if (shutdownRequested) {
            return false;
        }
        String cleanText = text == null ? "" : text.trim();
        if (cleanText.length() == 0) {
            return false;
        }
        float clampedRate = clampRate(rate);
        if (!initialized) {
            pendingText = cleanText;
            pendingRate = clampedRate;
            return true;
        }
        return speakNow(cleanText, clampedRate);
    }

    public synchronized void stop() {
        pendingText = null;
        if (initialized) {
            try {
                tts.stop();
            } catch (Exception ignored) {
                // 忽略引擎释放过程中的停止异常。
            }
        }
    }

    public synchronized void shutdown() {
        shutdownRequested = true;
        pendingText = null;
        initialized = false;
        try {
            tts.stop();
            tts.shutdown();
        } catch (Exception ignored) {
            // 忽略引擎关闭异常。
        }
    }

    private boolean speakNow(String cleanText, float clampedRate) {
        try {
            tts.setSpeechRate(clampedRate);
            int code = tts.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, "cook-" + System.currentTimeMillis());
            return code == TextToSpeech.SUCCESS;
        } catch (Exception ignored) {
            return false;
        }
    }

    private float clampRate(float rate) {
        if (Float.isNaN(rate) || Float.isInfinite(rate)) {
            return 1.0f;
        }
        return Math.max(0.6f, Math.min(1.6f, rate));
    }
}
