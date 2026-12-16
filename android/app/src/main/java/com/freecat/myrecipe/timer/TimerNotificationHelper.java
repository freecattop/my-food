package com.freecat.myrecipe.timer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

import androidx.core.content.ContextCompat;

import com.freecat.myrecipe.MainActivity;

public class TimerNotificationHelper {
    public static final String CHANNEL_ID = "cooking_timer_alarm_v2";
    private static final int NOTIFICATION_ID_BASE = 1000;
    private static final int MAX_NOTIFICATION_SLOTS = 4;
    private static final long ALERT_DURATION_MILLIS = 60_000L;
    private static final Object ALERT_LOCK = new Object();
    private static final Handler ALERT_HANDLER = new Handler(Looper.getMainLooper());
    private static Ringtone activeRingtone;
    private static Runnable autoStopRunnable;
    private final Context context;

    public TimerNotificationHelper(Context context) {
        this.context = context.getApplicationContext();
    }

    public void notifyTimerFinished(long recipeId, String recipeTitle, String label) {
        notifyTimerFinished(1, recipeId, recipeTitle, label);
    }

    public void notifyTimerFinished(int timerId, long recipeId, String recipeTitle, String label) {
        int slot = timerId > 0 ? timerId : 1;
        createChannel();
        Intent intent = new Intent(context, MainActivity.class);
        if (recipeId > 0) {
            intent.putExtra(MainActivity.EXTRA_OPEN_COOKING, true);
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                slot,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);
        Notification notification = builder
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(recipeTitle == null || recipeTitle.length() == 0 ? "蓝味食笺" : recipeTitle)
                .setContentText((label == null || label.length() == 0 ? "倒计时" : label) + "已完成")
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .setCategory(Notification.CATEGORY_ALARM)
                .setDefaults(Notification.DEFAULT_VIBRATE)
                .setSound(getAlarmUri(), AudioManager.STREAM_ALARM)
                .build();
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED)) {
            manager.notify(NOTIFICATION_ID_BASE + slot, notification);
        }
        playAlert();
        scheduleAutoStop();
    }

    public void cancelNotification(int timerId) {
        int slot = timerId > 0 ? timerId : 1;
        NotificationManager notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.cancel(NOTIFICATION_ID_BASE + slot);
        }
    }

    public void stopAlert() {
        stopAlert(true);
    }

    public void stopAlert(boolean cancelAllNotifications) {
        synchronized (ALERT_LOCK) {
            if (autoStopRunnable != null) {
                ALERT_HANDLER.removeCallbacks(autoStopRunnable);
                autoStopRunnable = null;
            }
            if (activeRingtone != null) {
                if (activeRingtone.isPlaying()) {
                    activeRingtone.stop();
                }
                activeRingtone = null;
            }
        }
        if (cancelAllNotifications) {
            NotificationManager notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (notificationManager != null) {
                for (int slot = 1; slot <= MAX_NOTIFICATION_SLOTS; slot++) {
                    notificationManager.cancel(NOTIFICATION_ID_BASE + slot);
                }
            }
        }
        cancelVibration();
    }

    private void scheduleAutoStop() {
        synchronized (ALERT_LOCK) {
            if (autoStopRunnable != null) {
                ALERT_HANDLER.removeCallbacks(autoStopRunnable);
            }
            autoStopRunnable = new Runnable() {
                @Override
                public void run() {
                    stopAlert();
                }
            };
            ALERT_HANDLER.postDelayed(autoStopRunnable, ALERT_DURATION_MILLIS);
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "烹饪倒计时提醒",
                NotificationManager.IMPORTANCE_HIGH);
        Uri alarmUri = getAlarmUri();
        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        channel.setSound(alarmUri, audioAttributes);
        channel.enableVibration(true);
        channel.setVibrationPattern(new long[]{0L, 500L, 250L, 500L, 250L, 500L});
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }
    }

    private void playAlert() {
        try {
            Uri soundUri = getAlarmUri();
            Ringtone ringtone = RingtoneManager.getRingtone(context, soundUri);
            if (ringtone != null) {
                ringtone.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
                synchronized (ALERT_LOCK) {
                    if (activeRingtone != null && activeRingtone.isPlaying()) {
                        activeRingtone.stop();
                    }
                    activeRingtone = ringtone;
                }
                ringtone.play();
            }
        } catch (Exception ignored) {
            // 系统提示音不可用时仍保留通知与震动。
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager manager = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            if (manager != null) {
                manager.getDefaultVibrator().vibrate(VibrationEffect.createWaveform(
                        new long[]{0L, 500L, 250L, 500L, 250L, 500L}, -1));
            }
        } else {
            Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null) {
                vibrator.vibrate(new long[]{0L, 500L, 250L, 500L, 250L, 500L}, -1);
            }
        }
    }

    private void cancelVibration() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager manager = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            if (manager != null) {
                manager.getDefaultVibrator().cancel();
            }
        } else {
            Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null) {
                vibrator.cancel();
            }
        }
    }

    private Uri getAlarmUri() {
        Uri alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        return alarmUri == null
                ? RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                : alarmUri;
    }
}
