package com.noillicedert.davlenie;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Пользовательский ночной интервал. Начало включительно, окончание — нет;
 * интервал может переходить через полночь. Равные границы означают, что
 * тихих часов нет: случайная установка «с 23 до 23» не должна глушить звук
 * на целые сутки.
 */
public final class QuietHours {
    private QuietHours() {
    }

    public static boolean isActive(long timestampMs, boolean enabled,
                                   int startHour, int endHour, TimeZone zone) {
        if (!enabled || startHour < 0 || startHour > 23
                || endHour < 0 || endHour > 23 || startHour == endHour) {
            return false;
        }
        Calendar calendar = Calendar.getInstance(zone);
        calendar.setTimeInMillis(timestampMs);
        int minuteOfDay = calendar.get(Calendar.HOUR_OF_DAY) * 60
                + calendar.get(Calendar.MINUTE);
        int start = startHour * 60;
        int end = endHour * 60;
        if (start < end) {
            return minuteOfDay >= start && minuteOfDay < end;
        }
        return minuteOfDay >= start || minuteOfDay < end;
    }

    public static String formatHour(int hour) {
        return String.format(java.util.Locale.ROOT, "%02d:00", hour);
    }

    public static String describe(int startHour, int endHour) {
        return formatHour(startHour) + "–" + formatHour(endHour);
    }
}
