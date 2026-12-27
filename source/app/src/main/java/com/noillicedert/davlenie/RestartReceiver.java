package com.noillicedert.davlenie;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.content.ContextCompat;

/** Возобновляет наблюдение после перезагрузки или обновления приложения. */
public final class RestartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        if (!Prefs.isMonitoringEnabled(context) || !MonitorController.hasPressureSensor(context)) {
            return;
        }
        // После перезагрузки это новая сессия наблюдения: ждём первый замер,
        // а не показываем признак отказа, оставшийся с прошлого запуска.
        Prefs.clearSensorFailure(context);
        // Даже если прошивка не даст поднять foreground-службу из фона,
        // расписание коротких измерений должно восстановиться после перезагрузки.
        PressureSampleScheduler.scheduleNext(context);
        try {
            Intent service = new Intent(context, PressureMonitorService.class)
                    .setAction(PressureMonitorService.ACTION_START);
            ContextCompat.startForegroundService(context, service);
        } catch (RuntimeException ignored) {
            // Если прошивка не разрешила старт из фона, наблюдение включится
            // при следующем открытии приложения: флаг намерения сохраняется.
        }
    }
}
