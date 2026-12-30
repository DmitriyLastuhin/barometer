package com.noillicedert.davlenie;

import java.util.ArrayList;
import java.util.List;

/**
 * Находит начало последнего заметного изменения давления в текущей серии.
 *
 * Расчёт повторяет {@link TrendCalculator} (средние около концов часового и
 * трёхчасового окна) и {@link AlertEvaluator} с гистерезисом. Учитывается
 * только текущая серия, начиная с {@code segmentStartMs}: после скачка высоты
 * или разрыва данных старая история не смешивается с новой.
 *
 * Событием считается переход в тревогу из спокойного состояния или смена
 * направления. Усиление той же тревоги (заметная → резкая) моментом нового
 * события не становится: это продолжение уже начавшегося изменения.
 */
public final class LastNotableChange {
    private static final long HOUR_MS = 60L * 60L * 1000L;
    private static final long THREE_HOURS_MS = 3L * HOUR_MS;

    /** Момент, когда заметное изменение впервые было зафиксировано. */
    public final long detectedAtMs;
    /** Изменение в гПа за выбранное окно в этот момент. */
    public final double deltaHpa;
    /** 1 или 3 — окно, которое дало событие. */
    public final int windowHours;

    private LastNotableChange(long detectedAtMs, double deltaHpa, int windowHours) {
        this.detectedAtMs = detectedAtMs;
        this.deltaHpa = deltaHpa;
        this.windowHours = windowHours;
    }

    /**
     * @param allSamples     показания в хронологическом порядке
     * @param segmentStartMs начало текущей серии (как в PressureEngine)
     * @return последнее событие или null, если заметных изменений не было
     */
    public static LastNotableChange find(List<Sample> allSamples, long segmentStartMs,
                                         long nowMs, Sensitivity sensitivity) {
        if (allSamples == null || allSamples.isEmpty() || sensitivity == null) {
            return null;
        }
        long start = segmentStartMs > 0L ? segmentStartMs : Long.MIN_VALUE;
        List<Sample> samples = new ArrayList<>();
        for (Sample s : allSamples) {
            if (s == null || !Double.isFinite(s.hpa) || s.timestampMs <= 0L
                    || s.timestampMs > nowMs || s.timestampMs < start) {
                continue;
            }
            samples.add(s);
        }
        if (samples.isEmpty()) {
            return null;
        }
        if (start == Long.MIN_VALUE) {
            start = samples.get(0).timestampMs;
        }
        // Окно хранения может обрезать начало длинной серии. Нельзя считать
        // отсутствующие до первого сохранённого показания часы наблюдёнными:
        // иначе через полчаса после обрезки можно принять короткое изменение
        // за полноценный часовой тренд. Всегда требуем час данных от первого
        // фактически доступного показания.
        long coverageStartMs = Math.max(start, samples.get(0).timestampMs);

        int n = samples.size();
        double[] prefix = new double[n + 1];
        for (int i = 0; i < n; i++) {
            prefix[i + 1] = prefix[i] + samples.get(i).hpa;
        }

        AlertState state = AlertState.NONE;
        LastNotableChange last = null;
        for (int i = 0; i < n; i++) {
            long t = samples.get(i).timestampMs;
            Double current = meanBetween(samples, prefix, t - TrendCalculator.CURRENT_WINDOW_MS,
                    t + 10_000L);
            if (current == null) {
                continue;
            }
            long covered = t - coverageStartMs;
            Double old1h = covered >= HOUR_MS
                    ? meanNearTarget(samples, prefix, t - HOUR_MS)
                    : null;
            Double old3h = covered >= THREE_HOURS_MS
                    ? meanNearTarget(samples, prefix, t - THREE_HOURS_MS)
                    : null;
            if (old1h == null && old3h == null) {
                continue;
            }
            TrendSnapshot snapshot = new TrendSnapshot(t, samples.get(i).hpa, t, start,
                    old1h == null ? null : current - old1h,
                    old3h == null ? null : current - old3h);

            AlertState next = AlertEvaluator.evaluate(state, snapshot, sensitivity, true, true);
            if (next == state) {
                continue;
            }
            boolean newEpisode = state == AlertState.NONE || state.direction != next.direction;
            if (next != AlertState.NONE && newEpisode) {
                AlertTexts.WindowDelta wd = AlertTexts.bestWindow(snapshot, next, sensitivity);
                if (wd != null) {
                    last = new LastNotableChange(t, wd.delta, wd.windowHours);
                }
            }
            state = next;
        }
        return last;
    }

    private static Double meanNearTarget(List<Sample> samples, double[] prefix, long targetMs) {
        int pos = lowerBound(samples, targetMs);
        int best = -1;
        long bestDiff = Long.MAX_VALUE;
        if (pos > 0) {
            best = pos - 1;
            bestDiff = targetMs - samples.get(best).timestampMs;
        }
        if (pos < samples.size()) {
            long diff = samples.get(pos).timestampMs - targetMs;
            // Строгое сравнение, как в TrendCalculator: при равном расстоянии
            // побеждает более раннее показание.
            if (diff < bestDiff) {
                bestDiff = diff;
                best = pos;
            }
        }
        if (best < 0 || bestDiff > TrendCalculator.OLD_SEARCH_TOLERANCE_MS) {
            return null;
        }
        long near = samples.get(best).timestampMs;
        return meanBetween(samples, prefix, near - TrendCalculator.OLD_WINDOW_MS,
                near + TrendCalculator.OLD_WINDOW_MS);
    }

    private static Double meanBetween(List<Sample> samples, double[] prefix,
                                      long fromMs, long toMs) {
        int left = lowerBound(samples, fromMs);
        int right = upperBound(samples, toMs);
        if (right <= left) {
            return null;
        }
        return (prefix[right] - prefix[left]) / (right - left);
    }

    /** Первый индекс с timestamp >= value. */
    private static int lowerBound(List<Sample> samples, long value) {
        int lo = 0;
        int hi = samples.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (samples.get(mid).timestampMs < value) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /** Первый индекс с timestamp > value. */
    private static int upperBound(List<Sample> samples, long value) {
        int lo = 0;
        int hi = samples.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (samples.get(mid).timestampMs <= value) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }
}
