package com.freecat.myrecipe.timer;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import com.freecat.myrecipe.db.AppDatabase;
import com.freecat.myrecipe.db.entity.ActiveTimer;
import com.freecat.myrecipe.db.entity.Recipe;

public class RecipeTimerManager {
    public static final String ACTION_TIMER_ALARM = "com.freecat.myrecipe.TIMER_ALARM";
    private final Context context;
    private final AppDatabase database;
    private final AlarmManager alarmManager;
    private final TimerNotificationHelper notificationHelper;

    public RecipeTimerManager(Context context) {
        this.context = context.getApplicationContext();
        database = AppDatabase.getInstance(context);
        alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        notificationHelper = new TimerNotificationHelper(context);
    }

    public ActiveTimer startTimer(long recipeId, Long stepId, String label, long durationSeconds) {
        if (durationSeconds < 1 || durationSeconds > 86400) {
            throw new IllegalArgumentException("计时需在1秒至24小时之间");
        }
        ensureTimerPermissions();
        cancelAlarm();
        notificationHelper.stopAlert();
        ActiveTimer timer = new ActiveTimer();
        timer.id = 1;
        timer.recipeId = recipeId;
        timer.stepId = stepId;
        timer.label = label == null ? "倒计时" : label;
        timer.endsAt = System.currentTimeMillis() + durationSeconds * 1000L;
        timer.remainingWhenPaused = 0L;
        timer.status = "running";
        database.activeTimerDao().upsert(timer);
        schedule(timer);
        return timer;
    }

    public ActiveTimer pauseTimer() {
        ActiveTimer timer = requiredTimer();
        if (!"running".equals(timer.status)) {
            return timer;
        }
        timer.remainingWhenPaused = Math.max(0L, timer.endsAt - System.currentTimeMillis());
        timer.endsAt = 0L;
        timer.status = "paused";
        cancelAlarm();
        database.activeTimerDao().upsert(timer);
        return timer;
    }

    public ActiveTimer resumeTimer() {
        ActiveTimer timer = requiredTimer();
        if (!"paused".equals(timer.status)) {
            return timer;
        }
        ensureTimerPermissions();
        if (timer.remainingWhenPaused < 1) {
            throw new IllegalStateException("倒计时已结束");
        }
        timer.endsAt = System.currentTimeMillis() + timer.remainingWhenPaused;
        timer.remainingWhenPaused = 0L;
        timer.status = "running";
        database.activeTimerDao().upsert(timer);
        schedule(timer);
        return timer;
    }

    public void cancelTimer() {
        cancelAlarm();
        notificationHelper.stopAlert();
        database.activeTimerDao().clearTimer();
    }

    public void restoreOnAppStart() {
        restore();
    }

    public void restoreOnDeviceBoot() {
        restore();
    }

    public void onAlarmExpired() {
        ActiveTimer timer = database.activeTimerDao().findTimer();
        if (timer == null || !"running".equals(timer.status)) {
            return;
        }
        if (timer.endsAt > System.currentTimeMillis()) {
            schedule(timer);
            return;
        }
        timer.status = "completed";
        timer.endsAt = 0L;
        timer.remainingWhenPaused = 0L;
        database.activeTimerDao().upsert(timer);
        Recipe recipe = timer.recipeId > 0 ? database.recipeDao().findById(timer.recipeId) : null;
        notificationHelper.notifyTimerFinished(timer.recipeId,
                recipe == null ? "蓝味食笺" : recipe.title, timer.label);
    }

    public TimerPermissionState getPermissionState() {
        TimerPermissionState state = new TimerPermissionState();
        state.notificationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        state.exactAlarmGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || (alarmManager != null && alarmManager.canScheduleExactAlarms());
        return state;
    }

    public void openNotificationSettings() {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    public void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    public long getRemainingMillis(ActiveTimer timer) {
        if (timer == null) {
            return 0L;
        }
        if ("paused".equals(timer.status)) {
            return timer.remainingWhenPaused;
        }
        if ("running".equals(timer.status)) {
            return Math.max(0L, timer.endsAt - System.currentTimeMillis());
        }
        return 0L;
    }

    private void restore() {
        ActiveTimer timer = database.activeTimerDao().findTimer();
        if (timer == null || !"running".equals(timer.status)) {
            return;
        }
        if (timer.endsAt <= System.currentTimeMillis()) {
            timer.status = "completed";
            timer.endsAt = 0L;
            timer.remainingWhenPaused = 0L;
            database.activeTimerDao().upsert(timer);
            return;
        }
        if (getPermissionState().exactAlarmGranted) {
            schedule(timer);
        }
    }

    private void ensureTimerPermissions() {
        TimerPermissionState state = getPermissionState();
        if (!state.notificationGranted) {
            throw new IllegalStateException("需要通知权限后才能启动倒计时");
        }
        if (!state.exactAlarmGranted) {
            throw new IllegalStateException("需要精确闹钟权限后才能启动倒计时");
        }
    }

    private ActiveTimer requiredTimer() {
        ActiveTimer timer = database.activeTimerDao().findTimer();
        if (timer == null || "completed".equals(timer.status)) {
            throw new IllegalStateException("当前没有可操作的倒计时");
        }
        return timer;
    }

    private void schedule(ActiveTimer timer) {
        if (alarmManager == null) {
            throw new IllegalStateException("设备不支持倒计时提醒");
        }
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endsAt, alarmPendingIntent());
    }

    private void cancelAlarm() {
        if (alarmManager != null) {
            alarmManager.cancel(alarmPendingIntent());
        }
    }

    private PendingIntent alarmPendingIntent() {
        Intent intent = new Intent(context, TimerAlarmReceiver.class);
        intent.setAction(ACTION_TIMER_ALARM);
        return PendingIntent.getBroadcast(context, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static class TimerPermissionState {
        public boolean notificationGranted;
        public boolean exactAlarmGranted;
    }
}
