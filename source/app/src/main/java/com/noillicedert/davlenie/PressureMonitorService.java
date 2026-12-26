package com.noillicedert.davlenie;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;

/**
 * Показывает постоянное уведомление о включённом наблюдении и хранит сессию
 * давления. Сам датчик служба непрерывно не слушает и wake lock не держит:
 * короткие фоновые измерения раз в 15 минут выполняет PressureSampleReceiver.
 */
public final class PressureMonitorService extends Service {
    public static final String ACTION_START =
            "com.noillicedert.davlenie.action.START_MONITORING";
    public static final String ACTION_STOP =
            "com.noillicedert.davlenie.action.STOP_MONITORING";

    private PressureEngine engine;
    private boolean started;
    private static volatile PressureMonitorService running;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable staleNotificationCheck = this::checkStaleNotification;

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
            handler.removeCallbacks(staleNotificationCheck);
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
        scheduleStaleNotificationCheck();
    }

    private void stopMonitoringAndSelf() {
        handler.removeCallbacks(staleNotificationCheck);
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
        handler.removeCallbacks(staleNotificationCheck);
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

    /**
     * Через две минуты без новых показаний возвращает в уведомление
     * состояние «Датчик не отвечает» с временем последнего обновления.
     * Пока устройство спит в Doze, сообщение обработчика может прийти
     * с задержкой — тогда текст обновится при ближайшем пробуждении.
     */
    private void checkStaleNotification() {
        if (engine == null || !Prefs.isMonitoringEnabled(this)) {
            return;
        }
        long now = System.currentTimeMillis();
        TrendSnapshot snapshot = engine.getSnapshot(now);
        if (snapshot.hasReading()
                && snapshot.latestAgeMs(now) > PressureEngine.STALE_AFTER_MS) {
            startInForeground();
        } else {
            scheduleStaleNotificationCheck();
        }
    }

    private void scheduleStaleNotificationCheck() {
        handler.removeCallbacks(staleNotificationCheck);
        if (engine == null || !Prefs.isMonitoringEnabled(this)) {
            return;
        }
        long now = System.currentTimeMillis();
        TrendSnapshot snapshot = engine.getSnapshot(now);
        if (!snapshot.hasReading()) {
            return;
        }
        long remaining = PressureEngine.STALE_AFTER_MS - snapshot.latestAgeMs(now);
        if (remaining <= 0L) {
            return;
        }
        handler.postDelayed(staleNotificationCheck, remaining + 1_000L);
    }
}
