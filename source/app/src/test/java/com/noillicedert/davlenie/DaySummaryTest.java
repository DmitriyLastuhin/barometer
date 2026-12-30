package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class DaySummaryTest {
    private static final long MIN = 60_000L;
    private static final long HOUR = 60L * MIN;
    private static final long NOW = 1_800_000_000_000L;

    @Test
    public void emptyOrInvalidHistoryHasNoSummary() {
        assertNull(DaySummary.compute(null, NOW));
        assertNull(DaySummary.compute(new ArrayList<>(), NOW));
        List<Sample> onlyOld = Arrays.asList(
                new Sample(NOW - 24 * HOUR - 1, 1013.0),
                new Sample(NOW + 2 * MIN, 1013.0));
        assertNull(DaySummary.compute(onlyOld, NOW));
        assertNull(DaySummary.compute(Arrays.asList(
                new Sample(NOW - HOUR, Double.NaN),
                new Sample(NOW - HOUR, Double.POSITIVE_INFINITY)), NOW));
    }

    @Test
    public void summaryCoversLastDayWithExtremeTimesAndChange() {
        List<Sample> list = Arrays.asList(
                new Sample(NOW - 25 * HOUR, 1000.0),
                new Sample(NOW - 23 * HOUR, 1001.0),
                new Sample(NOW - 4 * HOUR, 995.0),
                new Sample(NOW - 2 * HOUR, 1005.0),
                new Sample(NOW - HOUR, 1000.0),
                new Sample(NOW + 5 * MIN, 9999.0));
        DaySummary s = DaySummary.compute(list, NOW);
        assertNotNull(s);
        assertEquals(4, s.count);
        assertEquals(995.0, s.minHpa, 0.0001);
        assertEquals(NOW - 4 * HOUR, s.minAtMs);
        assertEquals(1005.0, s.maxHpa, 0.0001);
        assertEquals(NOW - 2 * HOUR, s.maxAtMs);
        assertEquals(1001.0, s.firstHpa, 0.0001);
        assertEquals(NOW - 23 * HOUR, s.firstAtMs);
        assertEquals(1000.0, s.lastHpa, 0.0001);
        assertEquals(NOW - HOUR, s.lastAtMs);
        assertEquals(-1.0, s.changeHpa(), 0.0001);
    }

    @Test
    public void equalValuesKeepEarliestTimestamp() {
        List<Sample> list = Arrays.asList(
                new Sample(NOW - 24 * HOUR, 1009.0),
                new Sample(NOW - 5 * HOUR, 1010.0),
                new Sample(NOW - 3 * HOUR, 1000.0),
                new Sample(NOW - 2 * HOUR, 1000.0),
                new Sample(NOW - HOUR, 1000.0));
        DaySummary s = DaySummary.compute(list, NOW);
        assertNotNull(s);
        assertEquals(1000.0, s.minHpa, 0.0001);
        assertEquals(NOW - 5 * HOUR, s.maxAtMs);
        assertEquals(NOW - 3 * HOUR, s.minAtMs);
    }

    @Test
    public void windowBoundariesAreInclusiveAndSmallClockSkewIsAllowed() {
        List<Sample> list = Arrays.asList(
                new Sample(NOW - 24 * HOUR, 1001.0),
                new Sample(NOW + 30_000L, 1003.0));
        DaySummary s = DaySummary.compute(list, NOW);
        assertNotNull(s);
        assertEquals(2, s.count);
        assertEquals(1003.0, s.lastHpa, 0.0001);
        assertEquals(NOW + 30_000L, s.lastAtMs);
    }

    @Test
    public void singleReadingHasEqualMinimumAndMaximum() {
        List<Sample> list = Arrays.asList(new Sample(NOW - HOUR, 1011.5));
        DaySummary s = DaySummary.compute(list, NOW);
        assertNotNull(s);
        assertEquals(1, s.count);
        assertEquals(s.minHpa, s.maxHpa, 0.0001);
        assertEquals(NOW - HOUR, s.minAtMs);
        assertEquals(NOW - HOUR, s.maxAtMs);
        assertEquals(0.0, s.changeHpa(), 0.0001);
    }

    @Test
    public void twoReadingsGivesTwoCountsAndZeroSpan() {
        List<Sample> list = Arrays.asList(
                new Sample(NOW - 2 * HOUR, 1000.0),
                new Sample(NOW - HOUR, 1000.0));
        DaySummary s = DaySummary.compute(list, NOW);
        assertNotNull(s);
        assertEquals(2, s.count);
        assertEquals(NOW - 2 * HOUR, s.minAtMs);
        assertEquals(NOW - 2 * HOUR, s.maxAtMs);
        assertEquals(NOW - 2 * HOUR, s.firstAtMs);
        assertEquals(NOW - HOUR, s.lastAtMs);
        assertEquals(0.0, s.changeHpa(), 0.0001);
    }

    @Test
    public void fewHoursOfHistoryAreNotEnoughForDayChange() {
        List<Sample> list = Arrays.asList(
                new Sample(NOW - 4 * HOUR, 1000.0),
                new Sample(NOW - 3 * HOUR, 1004.0),
                new Sample(NOW - 2 * HOUR, 1008.0),
                new Sample(NOW - HOUR, 1012.0));
        DaySummary s = DaySummary.compute(list, NOW);
        assertNotNull(s);
        assertEquals(12.0, s.changeHpa(), 0.0001);
        assertEquals(3 * HOUR, s.coverageMs());
        assertFalse(s.hasSufficientCoverage());
    }

    @Test
    public void singleReadingHasZeroCoverageAndIsNotDayTrend() {
        DaySummary s = DaySummary.compute(
                Arrays.asList(new Sample(NOW - HOUR, 1011.5)), NOW);
        assertNotNull(s);
        assertEquals(0L, s.coverageMs());
        assertFalse(s.hasSufficientCoverage());
    }

    @Test
    public void almostFullDayOfContinuousObservationsPassesCoverage() {
        List<Sample> list = new ArrayList<>();
        for (long t = NOW - 23 * HOUR; t <= NOW - HOUR; t += 15 * MIN) {
            list.add(new Sample(t, 1000.0));
        }
        DaySummary enough = DaySummary.compute(list, NOW);
        assertNotNull(enough);
        assertEquals(22 * HOUR, enough.coverageMs());
        assertTrue(enough.hasSufficientCoverage());

        List<Sample> shorter = new ArrayList<>(list);
        shorter.remove(0);
        DaySummary justShort = DaySummary.compute(shorter, NOW);
        assertNotNull(justShort);
        assertFalse(justShort.hasSufficientCoverage());
    }

    @Test
    public void twoReadingsADayApartDoNotPretendToCoverAlmostFullDay() {
        DaySummary s = DaySummary.compute(Arrays.asList(
                new Sample(NOW - 23 * HOUR, 1000.0),
                new Sample(NOW - HOUR, 1005.0)), NOW);
        assertNotNull(s);
        // В длинном перерыве наблюдений не было; засчитываем только
        // допустимую длительность одного обычного фонового промежутка.
        assertEquals(DaySummary.MAX_CREDITED_GAP_MS, s.coverageMs());
        assertFalse(s.hasSufficientCoverage());
        assertEquals(5.0, s.changeHpa(), 0.0001);
    }

    @Test
    public void longGapIsCappedButOrdinaryBackgroundIntervalsCountInFull() {
        List<Sample> list = new ArrayList<>();
        for (long t = NOW - 5 * HOUR; t <= NOW - HOUR; t += 30 * MIN) {
            list.add(new Sample(t, 1000.0));
        }
        DaySummary normal = DaySummary.compute(list, NOW);
        assertNotNull(normal);
        assertEquals(4 * HOUR, normal.coverageMs());
        assertFalse(normal.hasSufficientCoverage());

        DaySummary overLongGap = DaySummary.compute(Arrays.asList(
                new Sample(NOW - 4 * HOUR, 1000.0),
                new Sample(NOW - HOUR, 1002.0)), NOW);
        assertNotNull(overLongGap);
        assertEquals(DaySummary.MAX_CREDITED_GAP_MS, overLongGap.coverageMs());
    }
}
