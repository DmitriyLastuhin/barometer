package com.noillicedert.davlenie;

import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorManager;

import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

/** Запуск и остановка наблюдения по явному действию пользователя. */
public final class MonitorController {
    private MonitorController() {
    }

    public static boolean hasPressureSensor(Context c) {
        SensorManager sm = (SensorManager) c.getApplicationContext()
                .getSystemService(Context.SENSOR_SERVICE);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_PRESSURE) != null;
    }

    public static boolean hasNotificationPermission(Context c) {
        return NotificationManagerCompat.from(c).areNotificationsEnabled();
    }

    /**
     * Помечает наблюдение включённым и запускает foreground-службу.
     * false означает, что система не разрешила запуск.
     */
    public static boolean start(Context c) {
        if (!hasPressureSensor(c)) {
            return false;
        }
        Prefs.setMonitoringEnabled(c, true);
        // Новое включение наблюдения начинается без старого признака отказа.
        Prefs.clearSensorFailure(c);
        try {
            Intent i = new Intent(c, PressureMonitorService.class)
                    .setAction(PressureMonitorService.ACTION_START);
            ContextCompat.startForegroundService(c, i);
            PressureSampleScheduler.scheduleNext(c);
            return true;
        } catch (RuntimeException e) {
            Prefs.setMonitoringEnabled(c, false);
            PressureSampleScheduler.cancel(c);
            return false;
        }
    }

    /** Мгновенно снимает тревогу и прекращает фоновое наблюдение. История остаётся. */
    public static void stop(Context c) {
        Prefs.setMonitoringEnabled(c, false);
        Prefs.clearSensorFailure(c);
        PressureSampleScheduler.cancel(c);
        PressureEngine.get(c).stopMonitoringSession();
        c.stopService(new Intent(c, PressureMonitorService.class));
    }
}
