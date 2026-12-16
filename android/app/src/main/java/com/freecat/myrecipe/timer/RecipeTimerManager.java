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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class RecipeTimerManager {
    public static final String ACTION_TIMER_ALARM = "com.freecat.myrecipe.TIMER_ALARM";
    public static final String EXTRA_TIMER_ID = "timerId";
    public static final int MAX_TIMERS = 4;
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
        List<ActiveTimer> existingTimers = database.activeTimerDao().listTimers();
        int slotId = findTargetSlot(existingTimers, recipeId, stepId);
        cancelAlarm(slotId);
        notificationHelper.cancelNotification(slotId);
        if (!hasCompletedTimerExcluding(existingTimers, slotId)) {
            notificationHelper.stopAlert(false);
        }
        ActiveTimer timer = new ActiveTimer();
        timer.id = slotId;
        timer.recipeId = recipeId;
        timer.stepId = stepId;
        timer.label = label == null || label.trim().length() == 0 ? "倒计时" : label.trim();
        timer.durationSeconds = durationSeconds;
        timer.endsAt = System.currentTimeMillis() + durationSeconds * 1000L;
        timer.remainingWhenPaused = 0L;
        timer.status = "running";
        database.activeTimerDao().upsert(timer);
        schedule(timer);
        return timer;
    }

    public ActiveTimer pauseTimer() {
        return pauseTimer(0);
    }

    public ActiveTimer pauseTimer(int timerId) {
        ActiveTimer timer = requiredTimer(timerId);
        if (!"running".equals(timer.status)) {
            return timer;
        }
        timer.remainingWhenPaused = Math.max(0L, timer.endsAt - System.currentTimeMillis());
        timer.endsAt = 0L;
        timer.status = "paused";
        cancelAlarm(timer.id);
        database.activeTimerDao().upsert(timer);
        return timer;
    }

    public ActiveTimer resumeTimer() {
        return resumeTimer(0);
    }

    public ActiveTimer resumeTimer(int timerId) {
        ActiveTimer timer = requiredTimer(timerId);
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
        cancelTimer(0);
    }

    public void cancelTimer(int timerId) {
        if (timerId <= 0) {
            for (int slot = 1; slot <= MAX_TIMERS; slot++) {
                cancelAlarm(slot);
            }
            notificationHelper.stopAlert(true);
            database.activeTimerDao().clearAll();
            return;
        }
        cancelAlarm(timerId);
        notificationHelper.cancelNotification(timerId);
        database.activeTimerDao().deleteById(timerId);
        List<ActiveTimer> remaining = database.activeTimerDao().listTimers();
        if (!hasCompletedTimerExcluding(remaining, -1)) {
            notificationHelper.stopAlert(false);
        }
    }

    public void cancelRecipeTimers() {
        List<ActiveTimer> timers = database.activeTimerDao().listTimers();
        for (ActiveTimer timer : timers) {
            if (timer.recipeId > 0) {
                cancelAlarm(timer.id);
                notificationHelper.cancelNotification(timer.id);
            }
        }
        database.activeTimerDao().clearRecipeTimers();
        List<ActiveTimer> remaining = database.activeTimerDao().listTimers();
        if (!hasCompletedTimerExcluding(remaining, -1)) {
            notificationHelper.stopAlert(false);
        }
    }

    public List<ActiveTimer> listTimers() {
        long now = System.currentTimeMillis();
        List<ActiveTimer> timers = database.activeTimerDao().listTimers();
        for (ActiveTimer timer : timers) {
            if ("running".equals(timer.status) && timer.endsAt <= now) {
                timer.status = "completed";
                timer.endsAt = 0L;
                timer.remainingWhenPaused = 0L;
                database.activeTimerDao().upsert(timer);
            }
        }
        return timers;
    }

    public void restoreOnAppStart() {
        restore();
    }

    public void restoreOnDeviceBoot() {
        restore();
    }

    public void onAlarmExpired() {
        onAlarmExpired(0);
    }

    public void onAlarmExpired(int timerId) {
        long now = System.currentTimeMillis();
        List<ActiveTimer> timers = database.activeTimerDao().listTimers();
        for (ActiveTimer timer : timers) {
            if (!"running".equals(timer.status)) {
                continue;
            }
            boolean due = timer.endsAt <= now || (timer.id == timerId && timer.endsAt <= now + 1500L);
            if (due) {
                timer.status = "completed";
                timer.endsAt = 0L;
                timer.remainingWhenPaused = 0L;
                database.activeTimerDao().upsert(timer);
                Recipe recipe = timer.recipeId > 0 ? database.recipeDao().findById(timer.recipeId) : null;
                notificationHelper.notifyTimerFinished(
                        timer.id,
                        timer.recipeId,
                        recipe == null ? "蓝味食笺" : recipe.title,
                        timer.label);
            } else if (timer.id == timerId) {
                schedule(timer);
            }
        }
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

    private int findTargetSlot(List<ActiveTimer> existingTimers, long recipeId, Long stepId) {
        if (recipeId > 0 && stepId != null) {
            for (ActiveTimer item : existingTimers) {
                if (item.recipeId == recipeId && stepId.equals(item.stepId)) {
                    return item.id;
                }
            }
        }
        Set<Integer> usedSlots = new HashSet<>();
        for (ActiveTimer item : existingTimers) {
            usedSlots.add(item.id);
        }
        for (int slot = 1; slot <= MAX_TIMERS; slot++) {
            if (!usedSlots.contains(slot)) {
                return slot;
            }
        }
        throw new IllegalStateException("最多同时开启 " + MAX_TIMERS + " 个炉灶倒计时，请先关闭或取消一个");
    }

    private boolean hasCompletedTimerExcluding(List<ActiveTimer> timers, int excludedId) {
        for (ActiveTimer item : timers) {
            if (item.id != excludedId && "completed".equals(item.status)) {
                return true;
            }
        }
        return false;
    }

    private void restore() {
        long now = System.currentTimeMillis();
        List<ActiveTimer> timers = database.activeTimerDao().listTimers();
        for (ActiveTimer timer : timers) {
            if (!"running".equals(timer.status)) {
                continue;
            }
            if (timer.endsAt <= now) {
                timer.status = "completed";
                timer.endsAt = 0L;
                timer.remainingWhenPaused = 0L;
                database.activeTimerDao().upsert(timer);
            } else if (getPermissionState().exactAlarmGranted) {
                schedule(timer);
            }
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

    private ActiveTimer requiredTimer(int timerId) {
        ActiveTimer timer = null;
        if (timerId > 0) {
            timer = database.activeTimerDao().findById(timerId);
        } else {
            List<ActiveTimer> timers = database.activeTimerDao().listTimers();
            for (ActiveTimer item : timers) {
                if (!"completed".equals(item.status)) {
                    timer = item;
                    break;
                }
            }
        }
        if (timer == null || "completed".equals(timer.status)) {
            throw new IllegalStateException("当前没有可操作的倒计时");
        }
        return timer;
    }

    private void schedule(ActiveTimer timer) {
        if (alarmManager == null) {
            throw new IllegalStateException("设备不支持倒计时提醒");
        }
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endsAt, alarmPendingIntent(timer.id));
    }

    private void cancelAlarm(int timerId) {
        if (alarmManager != null) {
            alarmManager.cancel(alarmPendingIntent(timerId));
        }
    }

    private PendingIntent alarmPendingIntent(int timerId) {
        int slot = timerId > 0 ? timerId : 1;
        Intent intent = new Intent(context, TimerAlarmReceiver.class);
        intent.setAction(ACTION_TIMER_ALARM);
        intent.putExtra(EXTRA_TIMER_ID, slot);
        return PendingIntent.getBroadcast(context, slot, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static class TimerPermissionState {
        public boolean notificationGranted;
        public boolean exactAlarmGranted;
    }
}
