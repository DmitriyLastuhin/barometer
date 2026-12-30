package com.noillicedert.davlenie;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Текстовое представление событий журнала и ограничение его размера. */
public final class AlertJournal {
    public static final int MAX_ENTRIES = 200;
    private static final Locale RU = Locale.forLanguageTag("ru-RU");

    private AlertJournal() {
    }

    /**
     * Одно событие одним узлом: дата и время, характер изменения, запрос
     * звука и ровно тот заголовок с пояснением, которые получил пользователь.
     */
    public static String describe(AlertRecord record, TimeZone zone) {
        if (record == null) {
            return "";
        }
        SimpleDateFormat format = new SimpleDateFormat("d MMMM, HH:mm", RU);
        format.setTimeZone(zone);
        String when = format.format(new Date(record.timestampMs));
        AlertState state = record.state;
        String kind;
        String audio;
        if (state.isCritical()) {
            kind = "Резкое изменение.";
            audio = record.soundRequested
                    ? "Звуковой сигнал разрешён." : "Звуковой сигнал не запрошен.";
        } else {
            kind = "Заметное, тихое изменение.";
            audio = record.soundRequested
                    ? "Звуковой сигнал разрешён." : "Без звука.";
        }
        StringBuilder out = new StringBuilder();
        out.append(when).append(". ").append(kind).append(' ').append(audio);
        if (!record.title.trim().isEmpty()) {
            out.append('\n').append(withEnd(record.title.trim()));
        }
        if (!record.body.trim().isEmpty()) {
            out.append(' ').append(record.body.trim());
        }
        return out.toString();
    }

    private static String withEnd(String text) {
        char last = text.charAt(text.length() - 1);
        return last == '.' || last == '!' || last == '?' || last == '…'
                ? text : text + ".";
    }
}
