package com.noillicedert.davlenie;

/** Состояние погодной тревоги. direction: -1 — падение, +1 — рост, 0 — нет тревоги. */
public enum AlertState {
    NONE(0, 0),
    WATCH_FALL(-1, 1),
    CRITICAL_FALL(-1, 2),
    WATCH_RISE(1, 1),
    CRITICAL_RISE(1, 2);

    public final int direction;
    public final int severity;

    AlertState(int direction, int severity) {
        this.direction = direction;
        this.severity = severity;
    }

    public boolean isCritical() {
        return severity == 2;
    }

    public boolean isWatch() {
        return severity == 1;
    }

    public boolean isFall() {
        return direction < 0;
    }

    public boolean isRise() {
        return direction > 0;
    }

    public static AlertState fromKey(String key) {
        if (key != null) {
            for (AlertState s : values()) {
                if (s.name().equals(key)) {
                    return s;
                }
            }
        }
        return NONE;
    }
}
