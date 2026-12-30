package com.noillicedert.davlenie;

import android.content.Context;
import android.content.SharedPreferences;

/** Единственное место, где хранятся пользовательские настройки и состояние тревоги. */
public final class Prefs {
    public static final String FILE = "settings";

    private static final String KEY_MONITORING = "monitoring_enabled";
    private static final String KEY_ONBOARDING = "onboarding_seen";
    private static final String KEY_SOUND = "sound_enabled";
    private static final String KEY_WATCH = "watch_enabled";
    private static final String KEY_RISE = "rise_enabled";
    private static final String KEY_SENSITIVITY = "sensitivity";
    private static final String KEY_LOW_VISION = "low_vision";
    private static final String KEY_ALERT_STATE = "alert_state";
    private static final String KEY_ALERT_TITLE = "alert_title";
    private static final String KEY_ALERT_BODY = "alert_body";
    private static final String KEY_LAST_SOUND_AT = "last_sound_at";
    private static final String KEY_SEGMENT_START = "segment_start_ms";
    private static final String KEY_LAST_PRUNE = "last_prune_ms";
    private static final String KEY_PRESSURE_UNIT = "pressure_unit";
    private static final String KEY_ALTITUDE_NORM_ENABLED = "altitude_norm_enabled";
    private static final String KEY_ALTITUDE_METERS = "altitude_meters";
    private static final String KEY_ALTITUDE_TIME_MS = "altitude_time_ms";
    private static final String KEY_ALTITUDE_PERMISSION_ASKED = "altitude_permission_asked";
    private static final String KEY_SENSOR_FAILURE_AT = "sensor_failure_at";
    private static final String KEY_QUIET_HOURS_ENABLED = "quiet_hours_enabled";
    private static final String KEY_QUIET_START_HOUR = "quiet_hours_start_hour";
    private static final String KEY_QUIET_END_HOUR = "quiet_hours_end_hour";
    private static final String KEY_HISTORY_RETENTION_DAYS = "history_retention_days";

    private Prefs() {
    }

    public static SharedPreferences sp(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean isMonitoringEnabled(Context c) {
        return sp(c).getBoolean(KEY_MONITORING, false);
    }

    public static void setMonitoringEnabled(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_MONITORING, value).apply();
    }

    public static boolean sawOnboarding(Context c) {
        return sp(c).getBoolean(KEY_ONBOARDING, false);
    }

    public static void setSawOnboarding(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_ONBOARDING, value).apply();
    }

    public static boolean isSoundEnabled(Context c) {
        return sp(c).getBoolean(KEY_SOUND, true);
    }

    public static void setSoundEnabled(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_SOUND, value).apply();
    }

    /** Тихие часы по умолчанию выключены и не меняют поведение без выбора пользователя. */
    public static boolean isQuietHoursEnabled(Context c) {
        return sp(c).getBoolean(KEY_QUIET_HOURS_ENABLED, false);
    }

    public static void setQuietHoursEnabled(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_QUIET_HOURS_ENABLED, value).apply();
    }

    public static int getQuietHoursStartHour(Context c) {
        return clampHour(sp(c).getInt(KEY_QUIET_START_HOUR, 23), 23);
    }

    public static void setQuietHoursStartHour(Context c, int value) {
        sp(c).edit().putInt(KEY_QUIET_START_HOUR, clampHour(value, 23)).apply();
    }

    public static int getQuietHoursEndHour(Context c) {
        return clampHour(sp(c).getInt(KEY_QUIET_END_HOUR, 7), 7);
    }

    public static void setQuietHoursEndHour(Context c, int value) {
        sp(c).edit().putInt(KEY_QUIET_END_HOUR, clampHour(value, 7)).apply();
    }

    private static int clampHour(int value, int fallback) {
        return value < 0 || value > 23 ? fallback : value;
    }

    /** Сколько суток хранить историю измерений; старые установки получают прежние семь. */
    public static HistoryRetention getHistoryRetention(Context c) {
        return HistoryRetention.fromDays(
                sp(c).getInt(KEY_HISTORY_RETENTION_DAYS, HistoryRetention.DAYS_7.days));
    }

    public static void setHistoryRetention(Context c, HistoryRetention value) {
        HistoryRetention safe = value == null ? HistoryRetention.DAYS_7 : value;
        sp(c).edit().putInt(KEY_HISTORY_RETENTION_DAYS, safe.days).apply();
    }

    public static boolean isWatchEnabled(Context c) {
        return sp(c).getBoolean(KEY_WATCH, true);
    }

    public static void setWatchEnabled(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_WATCH, value).apply();
    }

    public static boolean isRiseEnabled(Context c) {
        return sp(c).getBoolean(KEY_RISE, true);
    }

    public static void setRiseEnabled(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_RISE, value).apply();
    }

    public static Sensitivity getSensitivity(Context c) {
        return Sensitivity.fromKey(sp(c).getString(KEY_SENSITIVITY, Sensitivity.STANDARD.key));
    }

    public static void setSensitivity(Context c, Sensitivity value) {
        sp(c).edit().putString(KEY_SENSITIVITY, value.key).apply();
    }

    public static boolean isLowVision(Context c) {
        return sp(c).getBoolean(KEY_LOW_VISION, false);
    }

    public static void setLowVision(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_LOW_VISION, value).apply();
    }

    public static AlertState getAlertState(Context c) {
        return AlertState.fromKey(sp(c).getString(KEY_ALERT_STATE, AlertState.NONE.name()));
    }

    public static void setAlertState(Context c, AlertState state) {
        sp(c).edit().putString(KEY_ALERT_STATE, state.name()).apply();
    }

    public static String getAlertTitle(Context c) {
        return sp(c).getString(KEY_ALERT_TITLE, "");
    }

    public static String getAlertBody(Context c) {
        return sp(c).getString(KEY_ALERT_BODY, "");
    }

    public static void setAlertMessage(Context c, String title, String body) {
        sp(c).edit().putString(KEY_ALERT_TITLE, title).putString(KEY_ALERT_BODY, body).apply();
    }

    public static void clearAlertMessage(Context c) {
        sp(c).edit().remove(KEY_ALERT_TITLE).remove(KEY_ALERT_BODY).apply();
    }

    public static long getLastSoundAt(Context c) {
        return sp(c).getLong(KEY_LAST_SOUND_AT, 0L);
    }

    public static void setLastSoundAt(Context c, long value) {
        sp(c).edit().putLong(KEY_LAST_SOUND_AT, value).apply();
    }

    public static long getSegmentStart(Context c) {
        return sp(c).getLong(KEY_SEGMENT_START, 0L);
    }

    public static void setSegmentStart(Context c, long value) {
        sp(c).edit().putLong(KEY_SEGMENT_START, value).apply();
    }

    /**
     * Время последнего замера, на который датчик не ответил. Ноль — отказа нет.
     * Это не возраст показания: в фоне замеры плановые (раз в 15 минут), и
     * долгий промежуток между ними сам по себе отказом датчика не является.
     */
    public static long getSensorFailureAt(Context c) {
        return sp(c).getLong(KEY_SENSOR_FAILURE_AT, 0L);
    }

    public static void setSensorFailureAt(Context c, long value) {
        sp(c).edit().putLong(KEY_SENSOR_FAILURE_AT, value).apply();
    }

    public static void clearSensorFailure(Context c) {
        sp(c).edit().remove(KEY_SENSOR_FAILURE_AT).apply();
    }

    public static long getLastPrune(Context c) {
        return sp(c).getLong(KEY_LAST_PRUNE, 0L);
    }

    public static void setLastPrune(Context c, long value) {
        sp(c).edit().putLong(KEY_LAST_PRUNE, value).apply();
    }

    /** Новая установка и обновление без сохранённого выбора показывают мм рт. ст. */
    public static PressureUnit getPressureUnit(Context c) {
        return PressureUnit.fromKey(sp(c).getString(KEY_PRESSURE_UNIT,
                PressureUnit.MMHG.key));
    }

    public static void setPressureUnit(Context c, PressureUnit value) {
        sp(c).edit().putString(KEY_PRESSURE_UNIT, value.key).apply();
    }

    /** Необязательный показ высоты над уровнем моря (ключ сохранён прежним). */
    public static boolean isAltitudeNormEnabled(Context c) {
        return sp(c).getBoolean(KEY_ALTITUDE_NORM_ENABLED, true);
    }

    public static void setAltitudeNormEnabled(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_ALTITUDE_NORM_ENABLED, value).apply();
    }

    public static double getAltitudeMeters(Context c) {
        return sp(c).getFloat(KEY_ALTITUDE_METERS, Float.NaN);
    }

    public static long getAltitudeTimeMs(Context c) {
        return sp(c).getLong(KEY_ALTITUDE_TIME_MS, 0L);
    }

    public static void setAltitude(Context c, double meters, long timeMs) {
        sp(c).edit()
                .putFloat(KEY_ALTITUDE_METERS, (float) meters)
                .putLong(KEY_ALTITUDE_TIME_MS, timeMs)
                .apply();
    }

    public static void clearAltitude(Context c) {
        sp(c).edit()
                .remove(KEY_ALTITUDE_METERS)
                .remove(KEY_ALTITUDE_TIME_MS)
                .apply();
    }

    public static boolean hasAskedAltitudePermission(Context c) {
        return sp(c).getBoolean(KEY_ALTITUDE_PERMISSION_ASKED, false);
    }

    public static void setAskedAltitudePermission(Context c, boolean value) {
        sp(c).edit().putBoolean(KEY_ALTITUDE_PERMISSION_ASKED, value).apply();
    }

    /** Сбрасывает только состояние тревоги, не историю и не пользовательские настройки. */
    public static void resetAlertState(Context c) {
        sp(c).edit()
                .putString(KEY_ALERT_STATE, AlertState.NONE.name())
                .remove(KEY_ALERT_TITLE)
                .remove(KEY_ALERT_BODY)
                .apply();
    }
}
