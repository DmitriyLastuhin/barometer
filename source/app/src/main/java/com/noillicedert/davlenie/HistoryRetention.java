package com.noillicedert.davlenie;

/** Пользовательский срок хранения истории измерений. */
public enum HistoryRetention {
    DAYS_7(7),
    DAYS_30(30),
    DAYS_90(90);

    public final int days;

    HistoryRetention(int days) {
        this.days = days;
    }

    public long windowMs() {
        return days * 24L * 60L * 60L * 1000L;
    }

    public static HistoryRetention fromDays(int days) {
        for (HistoryRetention value : values()) {
            if (value.days == days) {
                return value;
            }
        }
        return DAYS_7;
    }
}
