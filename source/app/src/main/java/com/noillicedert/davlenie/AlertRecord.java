package com.noillicedert.davlenie;

/** Сохранённое событие журнала предупреждений. */
public final class AlertRecord {
    public final long timestampMs;
    public final AlertState state;
    public final String title;
    public final String body;
    public final boolean soundRequested;

    public AlertRecord(long timestampMs, AlertState state, String title, String body,
                       boolean soundRequested) {
        this.timestampMs = timestampMs;
        this.state = state == null ? AlertState.NONE : state;
        this.title = title == null ? "" : title;
        this.body = body == null ? "" : body;
        this.soundRequested = soundRequested;
    }
}
