package com.freecat.myrecipe.timer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

public class TimerAlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!RecipeTimerManager.ACTION_TIMER_ALARM.equals(intent.getAction())) {
            return;
        }
        final PendingResult pendingResult = goAsync();
        final Context applicationContext = context.getApplicationContext();
        final int timerId = intent.getIntExtra(RecipeTimerManager.EXTRA_TIMER_ID, 0);
        new Thread(new Runnable() {
            @Override
            public void run() {
                PowerManager powerManager = (PowerManager) applicationContext.getSystemService(Context.POWER_SERVICE);
                PowerManager.WakeLock wakeLock = powerManager == null ? null
                        : powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BlueFlavorRecipe:TimerAlarm");
                if (wakeLock != null) {
                    wakeLock.acquire(10_000L);
                }
                try {
                    new RecipeTimerManager(applicationContext).onAlarmExpired(timerId);
                } finally {
                    if (wakeLock != null && wakeLock.isHeld()) {
                        wakeLock.release();
                    }
                    pendingResult.finish();
                }
            }
        }).start();
    }
}
