package com.noillicedert.davlenie;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * Будит телефон на короткое измерение примерно раз в 15 минут.
 * Будильник не точный: Android может сдвинуть его в режиме Doze, зато
 * процессор спит между измерениями, а не держится разбуженным постоянно.
 */
public final class PressureSampleScheduler {
    public static final long INTERVAL_MS = 15L * 60L * 1000L;
    private static final int REQUEST_CODE = 7103;

    private PressureSampleScheduler() {
    }

    public static void scheduleNext(Context context) {
        scheduleNext(context, System.currentTimeMillis());
    }

    public static void scheduleNext(Context context, long nowMs) {
        Context app = context.getApplicationContext();
        AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                nowMs + INTERVAL_MS, pendingIntent(app));
    }

    public static void cancel(Context context) {
        Context app = context.getApplicationContext();
        AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(pendingIntent(app));
        }
    }

    private static PendingIntent pendingIntent(Context app) {
        Intent intent = new Intent(app, PressureSampleReceiver.class)
                .setAction(PressureSampleReceiver.ACTION_SAMPLE);
        return PendingIntent.getBroadcast(app, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
