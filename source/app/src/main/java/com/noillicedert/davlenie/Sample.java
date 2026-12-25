package com.noillicedert.davlenie;

/** Одно сохранённое показание встроенного барометра. */
public final class Sample {
    public final long timestampMs;
    public final double hpa;

    public Sample(long timestampMs, double hpa) {
        this.timestampMs = timestampMs;
        this.hpa = hpa;
    }
}
