package com.freecat.myrecipe.timer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootCompletedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            final PendingResult pendingResult = goAsync();
            final Context applicationContext = context.getApplicationContext();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        new RecipeTimerManager(applicationContext).restoreOnDeviceBoot();
                    } finally {
                        pendingResult.finish();
                    }
                }
            }).start();
        }
    }
}
