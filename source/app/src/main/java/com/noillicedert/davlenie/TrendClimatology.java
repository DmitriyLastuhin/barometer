package com.noillicedert.davlenie;

import java.util.Arrays;
import java.util.List;

/**
 * Сравнивает текущие изменения за час и три часа с уже накопленной историей.
 *
 * Прошлые изменения считаются той же формулой, что и строки главного экрана
 * ({@link TrendCalculator}): среднее около текущего момента минус среднее
 * около момента час/три часа назад. Для истории берётся не более одного
 * контрольного момента примерно в час, поэтому плотные замеры при открытом
 * экране не создают сотен почти одинаковых «случаев».
 *
 * Контрольные моменты последних трёх часов не входят в прошлое: иначе
 * текущее событие сравнивалось бы само с собой. Смена высоты и перерывы
 * более часа, как в PressureEngine, начинают новую серию.
 */
public final class TrendClimatology {
    public static final int MIN_SAMPLES = 48;
    public static final int RELATION_UNAVAILABLE = -1;
    public static final int RELATION_WEAKER = 0;
    public static final int RELATION_TYPICAL = 1;
    public static final int RELATION_STRONGER = 2;
    public static final int RELATION_MUCH_STRONGER = 3;
    private static final long HOUR_MS = 60L * 60L * 1000L;
    private static final long THREE_HOURS_MS = 3L * HOUR_MS;
    private static final long ANCHOR_SPACING_MS = HOUR_MS;
    private static final long EXCLUDE_RECENT_MS = THREE_HOURS_MS;
    private static final long GAP_RESET_MS = HOUR_MS;
    private static final long VERTICAL_REF_WINDOW_MS = 120_000L;
    private static final long VERTICAL_REF_TOLERANCE_MS = 65_000L;
    private static final double VERTICAL_JUMP_2MIN_HPA = 0.35;
    private static final double VERTICAL_JUMP_3MIN_HPA = 0.5;

    private final double[] magnitudes1h;
    private final double[] magnitudes3h;

    private TrendClimatology(double[] magnitudes1h, double[] magnitudes3h) {
        this.magnitudes1h = magnitudes1h;
        this.magnitudes3h = magnitudes3h;
    }

    public int sampleCount1h() {
        return magnitudes1h.length;
    }

    public int sampleCount3h() {
        return magnitudes3h.length;
    }

    /** Медиана прошлых абсолютных изменений; NaN, если случаев меньше 48. */
    public double typicalMagnitude1hHpa() {
        return median(magnitudes1h);
    }

    public double typicalMagnitude3hHpa() {
        return median(magnitudes3h);
    }

    /**
     * Словесное сравнение по уже показанным округлённым значениям. Если
     * текущее изменение совпало с обычным после округления, это «как обычно».
     * «Заметно больше» — только когда величина входит в верхние 10% прошлых.
     */
    public int typicalRelation1h(Double deltaHpa, PressureUnit unit) {
        return typicalRelation(deltaHpa, magnitudes1h, unit);
    }

    public int typicalRelation3h(Double deltaHpa, PressureUnit unit) {
        return typicalRelation(deltaHpa, magnitudes3h, unit);
    }

    private static int typicalRelation(Double deltaHpa, double[] sortedMagnitudes,
                                       PressureUnit unit) {
        if (deltaHpa == null || !Double.isFinite(deltaHpa)
                || sortedMagnitudes.length < MIN_SAMPLES) {
            return RELATION_UNAVAILABLE;
        }
        PressureUnit displayUnit = unit == null ? PressureUnit.MMHG : unit;
        double typical = median(sortedMagnitudes);
        long currentTenths = Math.round(displayUnit.fromHpa(Math.abs(deltaHpa)) * 10.0);
        long typicalTenths = Math.round(displayUnit.fromHpa(typical) * 10.0);
        if (currentTenths == typicalTenths) {
            return RELATION_TYPICAL;
        }
        if (currentTenths < typicalTenths) {
            return RELATION_WEAKER;
        }
        return percentileOfSorted(sortedMagnitudes, deltaHpa) >= 90
                ? RELATION_MUCH_STRONGER : RELATION_STRONGER;
    }

    private static double median(double[] sortedMagnitudes) {
        if (sortedMagnitudes.length < MIN_SAMPLES) {
            return Double.NaN;
        }
        int middle = sortedMagnitudes.length / 2;
        if ((sortedMagnitudes.length & 1) == 1) {
            return sortedMagnitudes[middle];
        }
        return (sortedMagnitudes[middle - 1] + sortedMagnitudes[middle]) / 2.0;
    }

    /**
     * @return процент прошлых magnitudes, которые не больше текущей по
     *         абсолютной величине; -1, если истории для сравнения недостаточно
     */
    public int percentile1h(Double currentDeltaHpa) {
        return percentileOfSorted(magnitudes1h, currentDeltaHpa);
    }

    public int percentile3h(Double currentDeltaHpa) {
        return percentileOfSorted(magnitudes3h, currentDeltaHpa);
    }

    static int percentileOfSorted(double[] sortedMagnitudes, Double delta) {
        if (delta == null || !Double.isFinite(delta) || sortedMagnitudes.length < MIN_SAMPLES) {
            return -1;
        }
        int notGreater = upperBound(sortedMagnitudes, Math.abs(delta));
        return (int) Math.round(100.0 * notGreater / sortedMagnitudes.length);
    }

    /**
     * @param samples показания в хронологическом порядке (как из PressureDb)
     * @param nowMs   момент, которым заканчиваются последние сутки
     */
    public static TrendClimatology compute(List<Sample> samples, long nowMs) {
        if (samples == null || samples.isEmpty()) {
            return new TrendClimatology(new double[0], new double[0]);
        }
        int size = 0;
        long[] times = new long[samples.size()];
        double[] values = new double[samples.size()];
        for (Sample s : samples) {
            if (s == null || s.timestampMs <= 0L || s.timestampMs > nowMs
                    || !Double.isFinite(s.hpa)) {
                continue;
            }
            times[size] = s.timestampMs;
            values[size] = s.hpa;
            size++;
        }
        if (size == 0 || times[0] > nowMs - EXCLUDE_RECENT_MS) {
            return new TrendClimatology(new double[0], new double[0]);
        }
        double[] prefix = new double[size + 1];
        for (int i = 0; i < size; i++) {
            prefix[i + 1] = prefix[i] + values[i];
        }

        long cutoff = nowMs - EXCLUDE_RECENT_MS;
        double[] collected1h = new double[Math.max(1, size / 60 + 1)];
        double[] collected3h = new double[collected1h.length];
        int count1h = 0;
        int count3h = 0;
        int segmentStart = 0;
        long lastAnchorMs = Long.MIN_VALUE;
        for (int i = 0; i < size && times[i] <= cutoff; i++) {
            if (i > 0 && times[i] <= times[i - 1]) {
                continue;
            }
            boolean newSegment = i == 0;
            if (i > 0 && !newSegment) {
                long elapsed = times[i] - times[i - 1];
                if (elapsed > GAP_RESET_MS) {
                    newSegment = true;
                } else {
                    Double reference = valueNear(times, values, i,
                            times[i] - VERTICAL_REF_WINDOW_MS, VERTICAL_REF_TOLERANCE_MS);
                    if (reference != null
                            && Math.abs(values[i] - reference) >= VERTICAL_JUMP_2MIN_HPA) {
                        newSegment = true;
                    } else if (elapsed > 180_000L
                            && Math.abs(values[i] - values[i - 1])
                            >= verticalJumpThresholdHpa(elapsed)) {
                        newSegment = true;
                    }
                }
            }
            if (newSegment) {
                segmentStart = i;
                lastAnchorMs = Long.MIN_VALUE;
            }
            if (lastAnchorMs != Long.MIN_VALUE
                    && times[i] - lastAnchorMs < ANCHOR_SPACING_MS) {
                continue;
            }
            lastAnchorMs = times[i];
            Double current = meanBetween(times, prefix, times[i],
                    segmentStart, i + 1, times[i] - TrendCalculator.CURRENT_WINDOW_MS, times[i]);
            if (current == null) {
                continue;
            }
            long covered = times[i] - times[segmentStart];
            Double old1h = covered >= HOUR_MS
                    ? oldMean(times, values, prefix, i, segmentStart, times[i] - HOUR_MS)
                    : null;
            if (old1h != null) {
                if (count1h == collected1h.length) {
                    collected1h = Arrays.copyOf(collected1h, count1h * 2);
                }
                collected1h[count1h++] = Math.abs(current - old1h);
            }
            Double old3h = covered >= THREE_HOURS_MS
                    ? oldMean(times, values, prefix, i, segmentStart,
                    times[i] - THREE_HOURS_MS)
                    : null;
            if (old3h != null) {
                if (count3h == collected3h.length) {
                    collected3h = Arrays.copyOf(collected3h, count3h * 2);
                }
                collected3h[count3h++] = Math.abs(current - old3h);
            }
        }
        double[] sorted1h = Arrays.copyOf(collected1h, count1h);
        double[] sorted3h = Arrays.copyOf(collected3h, count3h);
        Arrays.sort(sorted1h);
        Arrays.sort(sorted3h);
        return new TrendClimatology(sorted1h, sorted3h);
    }

    private static Double oldMean(long[] times, double[] values, double[] prefix,
                                  int anchorIndex, int segmentStart, long targetMs) {
        int lo = segmentStart;
        int hi = anchorIndex + 1;
        int pos = lowerBound(times, lo, hi, targetMs);
        int best = -1;
        long bestDiff = Long.MAX_VALUE;
        if (pos > lo) {
            best = pos - 1;
            bestDiff = targetMs - times[best];
        }
        if (pos < hi) {
            long diff = times[pos] - targetMs;
            if (diff < bestDiff) {
                best = pos;
                bestDiff = diff;
            }
        }
        if (best < 0 || bestDiff > TrendCalculator.OLD_SEARCH_TOLERANCE_MS) {
            return null;
        }
        long near = times[best];
        return meanBetween(times, prefix, times[anchorIndex], segmentStart, hi,
                near - TrendCalculator.OLD_WINDOW_MS,
                near + TrendCalculator.OLD_WINDOW_MS);
    }

    private static Double valueNear(long[] times, double[] values, int beforeIndex,
                                    long targetMs, long toleranceMs) {
        int pos = lowerBound(times, 0, beforeIndex, targetMs);
        int best = -1;
        long bestDiff = Long.MAX_VALUE;
        if (pos > 0) {
            best = pos - 1;
            bestDiff = targetMs - times[best];
        }
        if (pos < beforeIndex) {
            long diff = times[pos] - targetMs;
            if (diff < bestDiff) {
                best = pos;
                bestDiff = diff;
            }
        }
        if (best < 0 || bestDiff > toleranceMs) {
            return null;
        }
        return values[best];
    }

    private static Double meanBetween(long[] times, double[] prefix, long anchorMs,
                                      int segmentStart, int anchorExclusive,
                                      long fromMs, long toMs) {
        int left = Math.max(segmentStart, lowerBound(times, segmentStart, anchorExclusive, fromMs));
        int right = Math.min(anchorExclusive,
                upperBound(times, segmentStart, anchorExclusive, Math.min(toMs, anchorMs)));
        if (right <= left) {
            return null;
        }
        return (prefix[right] - prefix[left]) / (right - left);
    }

    private static double verticalJumpThresholdHpa(long gapMs) {
        double proportional = VERTICAL_JUMP_2MIN_HPA * Math.max(0L, gapMs) / 120_000.0;
        return Math.max(VERTICAL_JUMP_3MIN_HPA, proportional);
    }

    private static int lowerBound(long[] values, int from, int to, long target) {
        int lo = from;
        int hi = to;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (values[mid] < target) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static int upperBound(long[] values, int from, int to, long target) {
        int lo = from;
        int hi = to;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (values[mid] <= target) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static int upperBound(double[] sorted, double target) {
        int lo = 0;
        int hi = sorted.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sorted[mid] <= target) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }
}
