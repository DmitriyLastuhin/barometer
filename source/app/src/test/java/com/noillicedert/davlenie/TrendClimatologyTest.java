package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class TrendClimatologyTest {
    private static final long MIN = 60_000L;
    private static final long HOUR = 60L * MIN;
    private static final long DAY = 24L * HOUR;
    private static final long NOW = 1_800_000_000_000L;

    private static List<Sample> every15Minutes(long durationMs, double startHpa,
                                               double addedPerHour) {
        List<Sample> list = new ArrayList<>();
        long start = NOW - durationMs;
        for (long t = start; t <= NOW; t += 15 * MIN) {
            double hours = (t - start) / (double) HOUR;
            list.add(new Sample(t, startHpa + hours * addedPerHour));
        }
        return list;
    }

    @Test
    public void percentileNeedsEnoughCasesAndRejectsMissingDelta() {
        double[] only47 = new double[47];
        assertEquals(-1, TrendClimatology.percentileOfSorted(only47, 0.5));
        double[] sorted = new double[48];
        for (int i = 0; i < sorted.length; i++) {
            sorted[i] = i * 0.1;
        }
        assertEquals(-1, TrendClimatology.percentileOfSorted(sorted, null));
        assertEquals(-1, TrendClimatology.percentileOfSorted(sorted, Double.NaN));
        assertEquals(2, TrendClimatology.percentileOfSorted(sorted, 0.0));
        assertEquals(23, TrendClimatology.percentileOfSorted(sorted, 1.005));
        assertEquals(100, TrendClimatology.percentileOfSorted(sorted, 100.0));
        // Абсолютная величина: сильное падение и сильный рост равноправны.
        assertEquals(100, TrendClimatology.percentileOfSorted(sorted, -100.0));
    }

    @Test
    public void emptyOrShortHistoryProducesNoContext() {
        TrendClimatology empty = TrendClimatology.compute(null, NOW);
        assertEquals(0, empty.sampleCount1h());
        assertEquals(0, empty.sampleCount3h());
        assertEquals(-1, empty.percentile1h(1.0));
        assertTrue(Double.isNaN(empty.typicalMagnitude1hHpa()));
        assertTrue(Double.isNaN(empty.typicalMagnitude3hHpa()));
        assertEquals(TrendClimatology.RELATION_UNAVAILABLE,
                empty.typicalRelation1h(1.0, PressureUnit.HPA));

        TrendClimatology twoDays = TrendClimatology.compute(
                every15Minutes(2 * DAY, 1010.0, 1.0), NOW);
        assertEquals(45, twoDays.sampleCount1h());
        assertEquals(43, twoDays.sampleCount3h());
        assertEquals(-1, twoDays.percentile1h(1.0));
        assertEquals(-1, twoDays.percentile3h(3.0));
    }

    @Test
    public void sevenDaysGiveHourlyAndThreeHourlyDistributions() {
        TrendClimatology c = TrendClimatology.compute(
                every15Minutes(7 * DAY, 1010.0, 1.0), NOW);
        // Контрольные моменты от начала серии до now−3 часа: 166 часов.
        assertEquals(165, c.sampleCount1h());
        assertEquals(163, c.sampleCount3h());
        assertEquals(100, c.percentile1h(1.0));
        assertEquals(0, c.percentile1h(0.99));
        assertEquals(0, c.percentile1h(-0.99));
        assertEquals(100, c.percentile1h(-1.0));
        assertEquals(100, c.percentile3h(3.0));
        assertEquals(0, c.percentile3h(2.99));
        assertEquals(-1, c.percentile1h(null));
        assertEquals(-1, c.percentile3h(Double.NaN));
        assertEquals(1.0, c.typicalMagnitude1hHpa(), 0.000001);
        assertEquals(3.0, c.typicalMagnitude3hHpa(), 0.000001);
        assertEquals(TrendClimatology.RELATION_TYPICAL,
                c.typicalRelation1h(1.0, PressureUnit.HPA));
        assertEquals(TrendClimatology.RELATION_TYPICAL,
                c.typicalRelation1h(-1.0, PressureUnit.HPA));
        assertEquals(TrendClimatology.RELATION_WEAKER,
                c.typicalRelation1h(0.5, PressureUnit.HPA));
        assertEquals(TrendClimatology.RELATION_MUCH_STRONGER,
                c.typicalRelation1h(1.2, PressureUnit.HPA));
        assertEquals(TrendClimatology.RELATION_TYPICAL,
                c.typicalRelation3h(3.0, PressureUnit.HPA));
        assertEquals(TrendClimatology.RELATION_WEAKER,
                c.typicalRelation3h(2.5, PressureUnit.HPA));
        assertEquals(TrendClimatology.RELATION_MUCH_STRONGER,
                c.typicalRelation3h(3.2, PressureUnit.HPA));
    }

    @Test
    public void lastThreeHoursDoNotCompareCurrentEventWithItself() {
        List<Sample> list = every15Minutes(7 * DAY, 1010.0, 1.0);
        long start = list.get(0).timestampMs;
        // В последние два часа резко и плотно растёт давление. Эти точки
        // должны влиять на текущее значение, но не на прошлую историю.
        for (long t = NOW - 2 * HOUR; t <= NOW; t += 30_000L) {
            list.add(new Sample(t, 1025.0 + (t - (NOW - 2 * HOUR)) / 1_000_000.0));
        }
        list.sort((a, b) -> Long.compare(a.timestampMs, b.timestampMs));
        TrendClimatology c = TrendClimatology.compute(list, NOW);
        assertEquals(165, c.sampleCount1h());
        assertEquals(163, c.sampleCount3h());
        assertEquals(100, c.percentile1h(1.0));
        assertEquals(100, c.percentile3h(3.0));
    }

    @Test
    public void abruptHeightChangeStartsNewSeriesAndDoesNotDistortPast() {
        List<Sample> list = new ArrayList<>();
        long start = NOW - 6 * DAY;
        long jumpAt = NOW - 2 * DAY;
        for (long t = start; t <= NOW; t += 15 * MIN) {
            list.add(new Sample(t, t < jumpAt ? 1013.0 : 1033.0));
        }
        TrendClimatology c = TrendClimatology.compute(list, NOW);
        assertTrue(c.sampleCount1h() >= 48);
        assertTrue(c.sampleCount3h() >= 48);
        // Все допустимые прошлые изменения — нулевые; скачок 20 гПа не попал.
        assertEquals(100, c.percentile1h(0.0));
        assertEquals(100, c.percentile3h(0.0));
    }

    @Test
    public void tooOldAndFutureOrInvalidSamplesAreIgnored() {
        List<Sample> list = every15Minutes(7 * DAY, 1010.0, 0.0);
        list.add(new Sample(NOW + 30 * MIN, 1500.0));
        list.add(new Sample(NOW - 40 * DAY, Double.NaN));
        list.add(new Sample(NOW - 41 * DAY, 2000.0));
        // Очень старый выброс лежит вне переданного семисуточного списка,
        // но даже если он передан, он не портит распределение нулевых изменений.
        TrendClimatology c = TrendClimatology.compute(list, NOW);
        assertEquals(165, c.sampleCount1h());
        assertEquals(100, c.percentile1h(0.0));
        assertEquals(100, c.percentile3h(0.0));
    }
}
