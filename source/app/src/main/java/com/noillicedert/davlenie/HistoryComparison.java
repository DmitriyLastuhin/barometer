package com.noillicedert.davlenie;

import java.util.ArrayList;
import java.util.List;

/**
 * Сравнение последних 24 часов с уже накопленными полными сутками.
 *
 * Окна по 24 часа отсчитываются назад от момента расчёта. В каждом окне
 * среднее взвешено по времени наблюдения, а охват считается по промежуткам
 * между соседними показаниями. Неполное окно не участвует: для него, как и
 * для строки «За сутки», нужно не менее 22 наблюдённых часов.
 *
 * Это описательное сравнение, а не норма здоровья и не прогноз. Предыдущие
 * сутки могут относиться к другой погоде и сезону.
 */
public final class HistoryComparison {
    public static final long WINDOW_MS = 24L * 60L * 60L * 1000L;
    public static final int MAX_PREVIOUS_INTERVALS = 90;

    public final double currentMeanHpa;
    /** Среднее сначала по каждому полному прошлому окну, затем по окнам. */
    public final double previousMeanHpa;
    public final int previousCount;
    /** Сколько прошлых средних оказалось выше/ниже/на уровне последних суток. */
    public final int previousHigherCount;
    public final int previousLowerCount;
    public final int previousEqualCount;

    private HistoryComparison(double currentMeanHpa, double previousMeanHpa,
                              int previousCount, int previousHigherCount,
                              int previousLowerCount, int previousEqualCount) {
        this.currentMeanHpa = currentMeanHpa;
        this.previousMeanHpa = previousMeanHpa;
        this.previousCount = previousCount;
        this.previousHigherCount = previousHigherCount;
        this.previousLowerCount = previousLowerCount;
        this.previousEqualCount = previousEqualCount;
    }

    /**
     * @param samples    показания в хронологическом порядке (как из PressureDb)
     * @param nowMs      конец последних суток
     * @param unit       единица отображения: от неё зависит, какие значения
     *                   считаются одинаковыми после округления до 0,1
     * @return сравнение или null, если последние сутки либо все предыдущие
     *         полные окна не имеют достаточного охвата
     */
    public static HistoryComparison compute(List<Sample> samples, long nowMs,
                                            PressureUnit unit) {
        if (samples == null || samples.isEmpty()) {
            return null;
        }
        PressureUnit displayUnit = unit == null ? PressureUnit.MMHG : unit;
        Interval[] intervals = new Interval[MAX_PREVIOUS_INTERVALS + 1];
        for (int i = 0; i < intervals.length; i++) {
            intervals[i] = new Interval();
        }
        for (Sample s : samples) {
            if (s == null || s.timestampMs <= 0L || !Double.isFinite(s.hpa)) {
                continue;
            }
            long age = nowMs - s.timestampMs;
            if (age < 0L) {
                continue;
            }
            long index = age / WINDOW_MS;
            if (index > MAX_PREVIOUS_INTERVALS) {
                continue;
            }
            intervals[(int) index].add(s);
        }
        Interval current = intervals[0];
        if (!current.isComplete()) {
            return null;
        }
        double currentMean = PressureAverage.timeWeightedMean(current.samples);
        if (!Double.isFinite(currentMean)) {
            return null;
        }

        List<Double> previousMeans = new ArrayList<>();
        for (int i = 1; i < intervals.length; i++) {
            if (intervals[i].isComplete()) {
                double mean = PressureAverage.timeWeightedMean(intervals[i].samples);
                if (Double.isFinite(mean)) {
                    previousMeans.add(mean);
                }
            }
        }
        if (previousMeans.isEmpty()) {
            return null;
        }

        double sumPrevious = 0.0;
        int higher = 0;
        int lower = 0;
        int equal = 0;
        long currentTenths = Math.round(displayUnit.fromHpa(currentMean) * 10.0);
        for (double mean : previousMeans) {
            sumPrevious += mean;
            long previousTenths = Math.round(displayUnit.fromHpa(mean) * 10.0);
            if (previousTenths > currentTenths) {
                higher++;
            } else if (previousTenths < currentTenths) {
                lower++;
            } else {
                equal++;
            }
        }
        return new HistoryComparison(currentMean, sumPrevious / previousMeans.size(),
                previousMeans.size(), higher, lower, equal);
    }

    private static final class Interval {
        final List<Sample> samples = new ArrayList<>();
        long previousAtMs;
        long coveredMs;

        void add(Sample s) {
            if (previousAtMs > 0L && s.timestampMs > previousAtMs) {
                coveredMs += Math.min(s.timestampMs - previousAtMs,
                        DaySummary.MAX_CREDITED_GAP_MS);
            }
            previousAtMs = s.timestampMs;
            samples.add(s);
        }

        boolean isComplete() {
            return coveredMs >= DaySummary.MIN_COVERAGE_MS && !samples.isEmpty();
        }
    }
}
