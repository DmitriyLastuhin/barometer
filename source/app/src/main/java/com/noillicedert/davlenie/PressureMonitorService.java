package com.noillicedert.davlenie;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;

/**
 * Показывает постоянное уведомление о включённом наблюдении и хранит сессию
 * давления. Сам датчик служба непрерывно не слушает и wake lock не держит:
 * короткие фоновые измерения раз в 15 минут выполняет PressureSampleReceiver.
 *
 * Уведомление не считает датчик сломанным по возрасту последнего показания:
 * в фоне между плановыми замерами оно просто показывает последнее давление и
 * его время. Признак «Датчик не отвечает» выставляет только реальный сбой
 * (см. Prefs.getSensorFailureAt): неудачный фоновый замер или молчание датчика
 * при открытом главном экране. Поэтому отложенный Doze будильник не приводит к
 * ложной тревоге и здесь не нужен таймер перепроверки.
 */
public final class PressureMonitorService extends Service {
    public static final String ACTION_START =
            "com.noillicedert.davlenie.action.START_MONITORING";
    public static final String ACTION_STOP =
            "com.noillicedert.davlenie.action.STOP_MONITORING";

    private PressureEngine engine;
    private boolean started;
    private static volatile PressureMonitorService running;

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        NotificationHelper.createChannels(this);
        engine = PressureEngine.get(this);
    }

    /**
     * Возвращает постоянное уведомление на место после нового показания.
     * На Android 13+ просто notify() не восстанавливает смахнутое
     * foreground-уведомление; для этого нужно снова вызвать startForeground().
     */
    static void refreshMonitorNotification(Context c) {
        PressureMonitorService service = running;
        if (service != null && Prefs.isMonitoringEnabled(c)) {
            service.startInForeground();
        } else {
            NotificationHelper.updateMonitorNotification(c);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            Prefs.setMonitoringEnabled(this, false);
            PressureSampleScheduler.cancel(this);
            stopMonitoringAndSelf();
            return START_NOT_STICKY;
        }
        if (!Prefs.isMonitoringEnabled(this)) {
            PressureSampleScheduler.cancel(this);
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        // startForegroundService обязывает показать уведомление в считанные секунды.
        startInForeground();
        PressureSampleScheduler.scheduleNext(this);
        if (started) {
            return START_STICKY;
        }
        if (!MonitorController.hasPressureSensor(this)) {
            Prefs.setMonitoringEnabled(this, false);
            PressureSampleScheduler.cancel(this);
            stopMonitoringAndSelf();
            return START_NOT_STICKY;
        }
        engine.startMonitoringSession();
        started = true;
        return START_STICKY;
    }

    private void startInForeground() {
        Notification notification = NotificationHelper.buildMonitorNotification(this);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NotificationHelper.MONITOR_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NotificationHelper.MONITOR_ID, notification);
        }
    }

    private void stopMonitoringAndSelf() {
        Prefs.clearSensorFailure(this);
        if (started) {
            engine.stopMonitoringSession();
            started = false;
        }
        NotificationManagerCompat.from(this).cancel(NotificationHelper.ALERT_ID);
        stopForeground(STOP_FOREGROUND_REMOVE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.cancel(NotificationHelper.MONITOR_ID);
        }
        stopSelf();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (running == this) {
            running = null;
        }
        if (!Prefs.isMonitoringEnabled(this)) {
            // Пользователь выключил наблюдение: снимаем расписание и уведомление.
            // При уничтожении процесса системой флаг остаётся true, и будильник
            // продолжает работать независимо от жизни службы.
            PressureSampleScheduler.cancel(this);
            NotificationManagerCompat.from(this).cancel(NotificationHelper.MONITOR_ID);
            stopForeground(STOP_FOREGROUND_REMOVE);
        }
        super.onDestroy();
    }
}
