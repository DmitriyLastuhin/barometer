package com.noillicedert.davlenie;

/** Текущее показание и изменение давления за часовое и трёхчасовое окна. */
public final class TrendSnapshot {
    public final long computedAtMs;
    public final double latestHpa;
    public final long latestTimestampMs;
    public final long segmentStartMs;
    public final Double delta1h;
    public final Double delta3h;

    public TrendSnapshot(long computedAtMs, double latestHpa, long latestTimestampMs,
                         long segmentStartMs, Double delta1h, Double delta3h) {
        this.computedAtMs = computedAtMs;
        this.latestHpa = latestHpa;
        this.latestTimestampMs = latestTimestampMs;
        this.segmentStartMs = segmentStartMs;
        this.delta1h = delta1h;
        this.delta3h = delta3h;
    }

    public static TrendSnapshot empty(long nowMs) {
        return new TrendSnapshot(nowMs, Double.NaN, 0L, nowMs, null, null);
    }

    public boolean hasReading() {
        return latestTimestampMs > 0L && !Double.isNaN(latestHpa);
    }

    public boolean hasAnyTrend() {
        return delta1h != null || delta3h != null;
    }

    public long latestAgeMs(long nowMs) {
        return hasReading() ? Math.max(0L, nowMs - latestTimestampMs) : Long.MAX_VALUE;
    }
}
