package com.noillicedert.davlenie;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

/**
 * Одно фоновое измерение по будильнику. Процессор просыпается на несколько
 * секунд, получает одно показание барометра и снова засыпает до следующего
 * пятнадцатиминутного будильника. Постоянный wake lock службе больше не нужен.
 */
public final class PressureSampleReceiver extends BroadcastReceiver {
    public static final String ACTION_SAMPLE =
            "com.noillicedert.davlenie.action.SAMPLE";

    private static final long WAKE_LOCK_TIMEOUT_MS = 30_000L;
    private static final long MAX_SAMPLE_WAIT_MS = 20_000L;
    private static final int SENSOR_PERIOD_US = 200_000;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_SAMPLE.equals(intent.getAction())) {
            return;
        }
        Context app = context.getApplicationContext();
        if (!Prefs.isMonitoringEnabled(app) || !MonitorController.hasPressureSensor(app)) {
            PressureSampleScheduler.cancel(app);
            return;
        }
        PendingResult result = goAsync();
        new SampleSession(app, result).start();
    }

    private static final class SampleSession implements SensorEventListener {
        private final Context app;
        private final PendingResult pendingResult;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private SensorManager sensorManager;
        private PowerManager.WakeLock wakeLock;
        private boolean finished;

        private final Runnable timeout = () -> fail();

        SampleSession(Context app, PendingResult pendingResult) {
            this.app = app;
            this.pendingResult = pendingResult;
        }

        void start() {
            // Следующий будильник ставим сразу: даже если датчик сейчас не
            // отдаст показание, напоминание о следующей проверке не потеряется.
            PressureSampleScheduler.scheduleNext(app);

            PowerManager pm = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
            if (pm == null) {
                fail();
                return;
            }
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "Davlenie:barometer-sample");
            wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS);

            sensorManager = (SensorManager) app.getSystemService(Context.SENSOR_SERVICE);
            Sensor sensor = sensorManager == null
                    ? null : sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE);
            if (sensor == null) {
                fail();
                return;
            }
            handler.postDelayed(timeout, MAX_SAMPLE_WAIT_MS);
            boolean registered;
            try {
                registered = sensorManager.registerListener(this, sensor,
                        SENSOR_PERIOD_US, 0, handler);
            } catch (RuntimeException e) {
                registered = false;
            }
            if (!registered) {
                fail();
            }
        }

        @Override
        public void onSensorChanged(SensorEvent event) {
            if (finished || event == null || event.sensor == null
                    || event.sensor.getType() != Sensor.TYPE_PRESSURE
                    || event.values == null || event.values.length == 0) {
                return;
            }
            float value = event.values[0];
            if (!Float.isFinite(value)) {
                return;
            }
            PressureEngine engine = PressureEngine.get(app);
            engine.startMonitoringSession();
            engine.acceptReading(value, System.currentTimeMillis());
            // Даже если отсчёт отброшен как слишком частый, после фоновой
            // проверки возвращаем смахнутое ранее уведомление наблюдения.
            PressureMonitorService.refreshMonitorNotification(app);
            finish();
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
            // Для барометра важнее стабильность временного ряда, а не оценка точности.
        }

        /** Штатное завершение: датчик ответил, показание обработано. */
        private void finish() {
            if (finished) {
                return;
            }
            finished = true;
            cleanup();
            pendingResult.finish();
        }

        /**
         * Замер не получил ответа датчика: подписка не удалась или истекло
         * время ожидания. Только это (а не долгий промежуток между плановыми
         * замерами) выставляет в уведомлении признак «Датчик не отвечает».
         */
        private void fail() {
            if (finished) {
                return;
            }
            finished = true;
            Prefs.setSensorFailureAt(app, System.currentTimeMillis());
            cleanup();
            PressureMonitorService.refreshMonitorNotification(app);
            pendingResult.finish();
        }

        private void cleanup() {
            handler.removeCallbacks(timeout);
            if (sensorManager != null) {
                sensorManager.unregisterListener(this);
            }
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        }
    }
}
