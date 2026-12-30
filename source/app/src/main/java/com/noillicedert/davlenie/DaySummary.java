package com.noillicedert.davlenie;

import java.util.List;

/**
 * Сводка за последние сутки: минимум, максимум и изменение от первого
 * показания. Окно скользящее — от «сейчас» назад на 24 часа, как в истории.
 */
public final class DaySummary {
    private static final long HOUR_MS = 60L * 60L * 1000L;
    public static final long WINDOW_MS = 24L * HOUR_MS;
    /**
     * Для честной подписи «За сутки» нужно наблюдать почти весь день.
     * Двадцать два часа из двадцати четырёх оставляют запас на плановый
     * интервал и задержки будильника, но не выдают несколько часов за сутки.
     */
    public static final long MIN_COVERAGE_MS = 22L * HOUR_MS;
    /**
     * Дольше этого перерыва без единого показания нельзя засчитывать как
     * наблюдённое время целиком: иначе два замера с разницей почти в сутки
     * выглядели бы полными сутками. Девяносто минут покрывают обычный
     * фоновый шаг и наблюдавшиеся задержки Doze.
     */
    public static final long MAX_CREDITED_GAP_MS = 90L * 60L * 1000L;
    private static final long FUTURE_SKEW_MS = 60_000L;

    public final long fromMs;
    public final long toMs;
    public final int count;
    public final double minHpa;
    public final long minAtMs;
    public final double maxHpa;
    public final long maxAtMs;
    public final double firstHpa;
    public final double lastHpa;
    public final long firstAtMs;
    public final long lastAtMs;
    private final long observedMs;

    private DaySummary(long fromMs, long toMs, int count,
                       double minHpa, long minAtMs, double maxHpa, long maxAtMs,
                       double firstHpa, long firstAtMs, double lastHpa, long lastAtMs,
                       long observedMs) {
        this.fromMs = fromMs;
        this.toMs = toMs;
        this.count = count;
        this.minHpa = minHpa;
        this.minAtMs = minAtMs;
        this.maxHpa = maxHpa;
        this.maxAtMs = maxAtMs;
        this.firstHpa = firstHpa;
        this.firstAtMs = firstAtMs;
        this.lastHpa = lastHpa;
        this.lastAtMs = lastAtMs;
        this.observedMs = observedMs;
    }

    /** Изменение от первого показания за сутки до последнего, в гПа. */
    public double changeHpa() {
        return lastHpa - firstHpa;
    }

    /** Сколько времени охватывают сохранённые показания внутри окна. */
    public long coverageMs() {
        return observedMs;
    }

    /**
     * Можно ли называть изменение суточным. Оно считается от первого до
     * последнего показания; при нескольких минутах или часах истории это ещё
     * не сутки, поэтому строка на главном экране говорит о нехватке данных.
     */
    public boolean hasSufficientCoverage() {
        return coverageMs() >= MIN_COVERAGE_MS;
    }

    /**
     * @param samples показания в хронологическом порядке
     * @return сводка или null, если за последние сутки валидных показаний нет
     */
    public static DaySummary compute(List<Sample> samples, long nowMs) {
        if (samples == null || samples.isEmpty()) {
            return null;
        }
        long from = nowMs - WINDOW_MS;
        long to = nowMs + FUTURE_SKEW_MS;

        int count = 0;
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        long minAt = 0L;
        long maxAt = 0L;
        Sample first = null;
        Sample last = null;
        Sample previous = null;
        long observedMs = 0L;

        for (Sample s : samples) {
            if (s == null || !Double.isFinite(s.hpa)) {
                continue;
            }
            if (s.timestampMs < from || s.timestampMs > to) {
                continue;
            }
            if (first == null || s.timestampMs < first.timestampMs) {
                first = s;
            }
            if (last == null || s.timestampMs >= last.timestampMs) {
                last = s;
            }
            if (previous != null && s.timestampMs > previous.timestampMs) {
                observedMs += Math.min(s.timestampMs - previous.timestampMs,
                        MAX_CREDITED_GAP_MS);
            }
            if (previous == null || s.timestampMs > previous.timestampMs) {
                previous = s;
            }
            count++;
            // При равных значениях оставляем первое по времени показание —
            // так время экстремума стабильно и не «переезжает» на каждый тик.
            if (s.hpa < min || (s.hpa == min && s.timestampMs < minAt)) {
                min = s.hpa;
                minAt = s.timestampMs;
            }
            if (s.hpa > max || (s.hpa == max && s.timestampMs < maxAt)) {
                max = s.hpa;
                maxAt = s.timestampMs;
            }
        }
        if (count == 0 || first == null || last == null) {
            return null;
        }
        return new DaySummary(from, to, count, min, minAt, max, maxAt,
                first.hpa, first.timestampMs, last.hpa, last.timestampMs, observedMs);
    }
}
