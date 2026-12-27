package com.noillicedert.davlenie;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.content.pm.PackageManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

/** Каналы и уведомления. Само приложение никогда не произносит текст голосом. */
public final class NotificationHelper {
    public static final int MONITOR_ID = 1;
    public static final int ALERT_ID = 2;
    public static final int TEST_ID = 3;

    static final String CH_MONITOR = "monitor_v1";
    static final String CH_CRITICAL_SOUND = "critical_sound_v1";
    static final String CH_CRITICAL_SILENT = "critical_silent_v1";
    static final String CH_WATCH = "watch_v1";

    private NotificationHelper() {
    }

    public static void createChannels(Context context) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }

        NotificationChannel monitor = new NotificationChannel(CH_MONITOR,
                context.getString(R.string.channel_monitor_name),
                NotificationManager.IMPORTANCE_LOW);
        monitor.setDescription(context.getString(R.string.channel_monitor_desc));
        monitor.setSound(null, null);
        monitor.enableVibration(false);
        monitor.setShowBadge(false);
        monitor.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(monitor);

        AudioAttributes soundAttrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        Uri soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        if (soundUri == null) {
            soundUri = android.provider.Settings.System.DEFAULT_NOTIFICATION_URI;
        }

        // DEFAULT, а не HIGH: звук есть, но всплывающего окна поверх экрана нет.
        NotificationChannel sound = new NotificationChannel(CH_CRITICAL_SOUND,
                context.getString(R.string.channel_critical_sound_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        sound.setDescription(context.getString(R.string.channel_critical_sound_desc));
        sound.setSound(soundUri, soundAttrs);
        sound.enableVibration(false);
        sound.setShowBadge(true);
        sound.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(sound);

        NotificationChannel criticalSilent = new NotificationChannel(CH_CRITICAL_SILENT,
                context.getString(R.string.channel_critical_silent_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        criticalSilent.setDescription(context.getString(R.string.channel_critical_silent_desc));
        criticalSilent.setSound(null, null);
        criticalSilent.enableVibration(false);
        criticalSilent.setShowBadge(true);
        criticalSilent.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(criticalSilent);

        NotificationChannel watch = new NotificationChannel(CH_WATCH,
                context.getString(R.string.channel_watch_name),
                NotificationManager.IMPORTANCE_LOW);
        watch.setDescription(context.getString(R.string.channel_watch_desc));
        watch.setSound(null, null);
        watch.enableVibration(false);
        watch.setShowBadge(false);
        watch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(watch);
    }

    public static Notification buildMonitorNotification(Context c) {
        Intent open = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(c, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(c, PressureMonitorService.class)
                .setAction(PressureMonitorService.ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(c, 2, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        MonitorContent monitor = monitorContent(c);
        return new NotificationCompat.Builder(c, CH_MONITOR)
                .setSmallIcon(R.drawable.ic_stat_pressure)
                .setColor(ContextCompat.getColor(c, R.color.primary))
                .setContentTitle(monitor.title)
                .setContentText(monitor.text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(monitor.bigText))
                .setContentIntent(content)
                .setOngoing(true)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(new NotificationCompat.Action(R.drawable.ic_stop_24,
                        c.getString(R.string.notification_stop), stopPi))
                .build();
    }

    private static MonitorContent monitorContent(Context c) {
        String title = c.getString(R.string.monitor_notification_title);
        long now = System.currentTimeMillis();
        TrendSnapshot snapshot = PressureEngine.get(c)
                .getSnapshot(now);
        // Возраст последнего показания не признак отказа: в фоне новый замер
        // бывает только раз в 15 минут (а Doze может его отложить). Показываем
        // «Датчик не отвечает» только после замера, который датчик не выполнил.
        boolean sensorFailed = SensorFailurePolicy.notificationShowsFailure(
                Prefs.getSensorFailureAt(c));
        if (!snapshot.hasReading()) {
            String noPressure = c.getString(sensorFailed
                    ? R.string.status_stale_title
                    : R.string.monitor_notification_no_pressure);
            return new MonitorContent(title, noPressure, noPressure);
        }
        String pressure = AlertTexts.valueWithUnit(c, snapshot.latestHpa);
        String time = Ui.formatTime(snapshot.latestTimestampMs);
        if (sensorFailed) {
            String text = c.getString(R.string.monitor_notification_stale, time);
            String details = text + "\n"
                    + c.getString(R.string.monitor_notification_pressure, pressure);
            return new MonitorContent(title, text, details);
        }
        String text = c.getString(R.string.monitor_notification_pressure_at, pressure, time);
        String details = text + "\n"
                + AlertTexts.mainTrendHour(c, snapshot.delta1h) + "\n"
                + AlertTexts.mainTrendThreeHours(c, snapshot.delta3h);
        return new MonitorContent(title, text, details);
    }

    private static final class MonitorContent {
        final String title;
        final String text;
        final String bigText;

        MonitorContent(String title, String text, String bigText) {
            this.title = title;
            this.text = text;
            this.bigText = bigText;
        }
    }

    /** Обновляет постоянное уведомление после нового показания или смены единиц. */
    public static void updateMonitorNotification(Context c) {
        if (!Prefs.isMonitoringEnabled(c)) {
            return;
        }
        notifyIfAllowed(c, MONITOR_ID, buildMonitorNotification(c));
    }

    public static void showAlert(Context c, AlertState state, String title, String body,
                                 boolean withSound) {
        createChannels(c);
        String channel;
        if (state.isCritical()) {
            channel = withSound ? CH_CRITICAL_SOUND : CH_CRITICAL_SILENT;
        } else {
            channel = CH_WATCH;
        }
        Notification n = new NotificationCompat.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_stat_pressure)
                .setColor(ContextCompat.getColor(c, R.color.primary))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(openAppIntent(c, 3))
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setLocalOnly(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(state.isCritical()
                        ? NotificationCompat.PRIORITY_DEFAULT
                        : NotificationCompat.PRIORITY_LOW)
                .build();
        notifyIfAllowed(c, ALERT_ID, n);
    }

    public static void showTest(Context c, boolean withSound) {
        createChannels(c);
        String title = c.getString(R.string.test_notification_title);
        String body = c.getString(R.string.test_notification_body);
        String channel = withSound ? CH_CRITICAL_SOUND : CH_CRITICAL_SILENT;
        Notification n = new NotificationCompat.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_stat_pressure)
                .setColor(ContextCompat.getColor(c, R.color.primary))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(openAppIntent(c, 4))
                .setAutoCancel(true)
                .setLocalOnly(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build();
        notifyIfAllowed(c, TEST_ID, n);
    }

    private static void notifyIfAllowed(Context c, int id, Notification n) {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            NotificationManagerCompat.from(c).notify(id, n);
        } catch (SecurityException ignored) {
            // Пользователь отозвал разрешение между проверкой и вызовом.
        }
    }

    private static PendingIntent openAppIntent(Context c, int requestCode) {
        Intent open = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, requestCode, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static void cancelAlert(Context c) {
        NotificationManagerCompat.from(c).cancel(ALERT_ID);
    }
}
