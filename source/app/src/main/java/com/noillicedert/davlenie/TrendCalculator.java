package com.noillicedert.davlenie;

import java.util.List;

/**
 * Считает изменение давления по средним значениям около концов окна.
 *
 * Это уменьшает влияние шума отдельного отсчёта. Старые показания до начала
 * текущего сегмента не используются: после изменения высоты (лифт, лестница)
 * они относятся уже к другому давлению.
 */
public final class TrendCalculator {
    private static final long HOUR_MS = 60L * 60L * 1000L;
    private static final long THREE_HOURS_MS = 3L * HOUR_MS;
    public static final long CURRENT_WINDOW_MS = 90_000L;
    public static final long OLD_WINDOW_MS = 90_000L;
    // В фоне будильник срабатывает нерегулярно: на реальном телефоне
    // промежутки доходили до 26 минут. Разрыв меньше GAP_RESET_MS (60 минут)
    // ещё считается одной серией, поэтому ищем ближайшее к часу/трём часам
    // показание в пределах половины этого интервала.
    public static final long OLD_SEARCH_TOLERANCE_MS = 30L * 60L * 1000L;

    private TrendCalculator() {
    }

    /**
     * Восстанавливает последний известный снимок на момент сохранённого
     * показания, а не на текущее время. Такой снимок нужен только для показа
     * до первого ответа датчика: по нему нельзя включать тревоги или считать,
     * что датчик уже ответил после запуска процесса.
     */
    public static TrendSnapshot restoreLastReading(List<Sample> samples,
                                                    long segmentStartMs) {
        if (samples == null || samples.isEmpty()) {
            return TrendSnapshot.empty(0L);
        }
        Sample latest = samples.get(samples.size() - 1);
        if (latest == null || !Double.isFinite(latest.hpa) || latest.timestampMs <= 0L) {
            return TrendSnapshot.empty(0L);
        }
        return compute(samples, segmentStartMs, latest.timestampMs);
    }

    public static TrendSnapshot compute(List<Sample> samples, long segmentStartMs, long nowMs) {
        if (samples == null || samples.isEmpty()) {
            return TrendSnapshot.empty(nowMs);
        }
        Sample latest = samples.get(samples.size() - 1);
        if (latest == null || Double.isNaN(latest.hpa) || latest.timestampMs <= 0L) {
            return TrendSnapshot.empty(nowMs);
        }

        Double currentMean = meanInRange(samples, segmentStartMs,
                nowMs - CURRENT_WINDOW_MS, nowMs + 10_000L);
        if (currentMean == null) {
            return new TrendSnapshot(nowMs, latest.hpa, latest.timestampMs,
                    segmentStartMs, null, null);
        }

        // Не называем изменение «за час» или «за три часа», пока с начала
        // текущей серии не накопилось хотя бы столько же времени. Широкий
        // допуск для нерегулярного будильника не должен превращать 30–45
        // минут истории в часовой тренд.
        long coveredMs = nowMs - segmentStartMs;
        Double old1h = coveredMs >= HOUR_MS
                ? meanNearTarget(samples, segmentStartMs,
                nowMs - HOUR_MS, OLD_SEARCH_TOLERANCE_MS, OLD_WINDOW_MS)
                : null;
        Double old3h = coveredMs >= THREE_HOURS_MS
                ? meanNearTarget(samples, segmentStartMs,
                nowMs - THREE_HOURS_MS, OLD_SEARCH_TOLERANCE_MS, OLD_WINDOW_MS)
                : null;

        Double delta1h = old1h == null ? null : currentMean - old1h;
        Double delta3h = old3h == null ? null : currentMean - old3h;
        return new TrendSnapshot(nowMs, latest.hpa, latest.timestampMs,
                segmentStartMs, delta1h, delta3h);
    }

    /**
     * Берёт среднее около ближайшего к целевому моменту показания.
     * При частом опросе это почти прежнее среднее около часа назад, а при
     * пятнадцатиминутном шаге — одно подходящее показание, а не пустота.
     */
    private static Double meanNearTarget(List<Sample> samples, long segmentStartMs,
                                         long targetMs, long toleranceMs, long windowMs) {
        Sample nearest = null;
        long bestDiff = Long.MAX_VALUE;
        for (Sample s : samples) {
            if (s == null || s.timestampMs < segmentStartMs) {
                continue;
            }
            long diff = Math.abs(s.timestampMs - targetMs);
            if (diff <= toleranceMs && diff < bestDiff) {
                nearest = s;
                bestDiff = diff;
            }
        }
        if (nearest == null) {
            return null;
        }
        return meanInRange(samples, segmentStartMs,
                nearest.timestampMs - windowMs, nearest.timestampMs + windowMs);
    }

    private static Double meanInRange(List<Sample> samples, long segmentStartMs,
                                      long fromMs, long toMs) {
        double sum = 0.0;
        int count = 0;
        for (Sample s : samples) {
            if (s == null || s.timestampMs < segmentStartMs) {
                continue;
            }
            if (s.timestampMs < fromMs || s.timestampMs > toMs) {
                continue;
            }
            if (!Double.isFinite(s.hpa)) {
                continue;
            }
            sum += s.hpa;
            count++;
        }
        return count == 0 ? null : sum / count;
    }
}
