package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class HistoryComparisonTest {
    private static final long MIN = 60_000L;
    private static final long DAY = 24L * 60L * MIN;
    private static final long NOW = 1_800_000_000_000L;

    /** Заполняет окно k (0 — последние сутки, 1 — предыдущие и т. д.). */
    private static void addFullWindow(List<Sample> out, int k, double hpa) {
        long end = NOW - k * DAY;
        long start = end - DAY;
        for (long t = start + 15 * MIN; t < end; t += 15 * MIN) {
            out.add(new Sample(t, hpa));
        }
        if (k == 0) {
            out.add(new Sample(end, hpa));
        }
    }

    @Test
    public void fewerThanTwoCompleteWindowsGiveNoComparison() {
        List<Sample> currentOnly = new ArrayList<>();
        addFullWindow(currentOnly, 0, 1010.0);
        assertNull(HistoryComparison.compute(currentOnly, NOW, PressureUnit.MMHG));

        List<Sample> currentAndPartial = new ArrayList<>(currentOnly);
        addFullWindow(currentAndPartial, 1, 1012.0);
        currentAndPartial.removeIf(s -> s.timestampMs < NOW - 2 * DAY + 18 * 60L * MIN);
        // В предыдущем окне осталось только 6 часов.
        assertNull(HistoryComparison.compute(currentAndPartial, NOW, PressureUnit.MMHG));
    }

    @Test
    public void singlePreviousWindowGivesMeanAndDirection() {
        List<Sample> list = new ArrayList<>();
        addFullWindow(list, 0, 1010.0);
        addFullWindow(list, 1, 1015.0);
        HistoryComparison c = HistoryComparison.compute(list, NOW, PressureUnit.HPA);
        assertNotNull(c);
        assertEquals(1010.0, c.currentMeanHpa, 0.0001);
        assertEquals(1015.0, c.previousMeanHpa, 0.0001);
        assertEquals(1, c.previousCount);
        assertEquals(1, c.previousHigherCount);
        assertEquals(0, c.previousLowerCount);
        assertEquals(0, c.previousEqualCount);
    }

    @Test
    public void allCompletePreviousDaysContributeEquallyAndTiesAreCounted() {
        List<Sample> list = new ArrayList<>();
        double[] values = {1010.0, 1012.0, 1009.0, 1010.0, 1011.0};
        for (int k = values.length - 1; k >= 0; k--) {
            addFullWindow(list, k, values[k]);
        }
        HistoryComparison c = HistoryComparison.compute(list, NOW, PressureUnit.HPA);
        assertNotNull(c);
        assertEquals(4, c.previousCount);
        assertEquals(1010.5, c.previousMeanHpa, 0.0001);
        // Предыдущие: 1012 выше, 1009 ниже, 1010 совпало, 1011 выше.
        assertEquals(2, c.previousHigherCount);
        assertEquals(1, c.previousLowerCount);
        assertEquals(1, c.previousEqualCount);
    }

    @Test
    public void incompleteOlderWindowIsExcludedNotAveraged() {
        List<Sample> list = new ArrayList<>();
        addFullWindow(list, 0, 1010.0);
        addFullWindow(list, 1, 1008.0);
        // У второго предыдущего интервала есть только последние четыре часа.
        for (long t = NOW - 3 * DAY + 20 * 60L * MIN; t < NOW - 2 * DAY; t += 15 * MIN) {
            list.add(new Sample(t, 1025.0));
        }
        list.sort((a, b) -> Long.compare(a.timestampMs, b.timestampMs));
        HistoryComparison c = HistoryComparison.compute(list, NOW, PressureUnit.HPA);
        assertNotNull(c);
        assertEquals(1, c.previousCount);
        assertEquals(1008.0, c.previousMeanHpa, 0.0001);
        assertEquals(0, c.previousHigherCount);
    }

    @Test
    public void incompleteLastDayGivesNoComparison() {
        List<Sample> list = new ArrayList<>();
        addFullWindow(list, 0, 1010.0);
        addFullWindow(list, 1, 1008.0);
        list.removeIf(s -> s.timestampMs >= NOW - 23 * 60L * MIN);
        assertNull(HistoryComparison.compute(list, NOW, PressureUnit.HPA));
    }

    @Test
    public void meansAreWeightedByTimeRatherThanByRowCount() {
        List<Sample> list = new ArrayList<>();
        addFullWindow(list, 1, 1000.0);
        // Первые три часа очень плотно, остаток суток редко и ниже.
        long start = NOW - DAY;
        for (long t = start + 15 * MIN; t < start + 3 * 60L * MIN; t += 28_000L) {
            list.add(new Sample(t, 1012.0));
        }
        for (long t = start + 3 * 60L * MIN + 15_000L; t <= NOW; t += 15 * MIN) {
            list.add(new Sample(t, 1010.0));
        }
        list.sort((a, b) -> Long.compare(a.timestampMs, b.timestampMs));
        HistoryComparison c = HistoryComparison.compute(list, NOW, PressureUnit.HPA);
        assertNotNull(c);
        // Простое среднее строк было бы выше 1011,5; по времени около 1010,25.
        assertEquals(1010.25, c.currentMeanHpa, 0.08);
    }

    @Test
    public void rankingUsesTheUnitActuallyShown() {
        List<Sample> list = new ArrayList<>();
        addFullWindow(list, 0, 1010.0);
        addFullWindow(list, 1, 1010.05);
        HistoryComparison mm = HistoryComparison.compute(list, NOW, PressureUnit.MMHG);
        assertNotNull(mm);
        assertEquals(1, mm.previousEqualCount);
        assertEquals(0, mm.previousHigherCount);

        HistoryComparison hpa = HistoryComparison.compute(list, NOW, PressureUnit.HPA);
        assertNotNull(hpa);
        assertEquals(1, hpa.previousHigherCount);
        assertEquals(0, hpa.previousEqualCount);
    }

    @Test
    public void futureAndInvalidSamplesDoNotCreateAnExtraDay() {
        List<Sample> list = new ArrayList<>();
        addFullWindow(list, 0, 1010.0);
        addFullWindow(list, 1, 1012.0);
        list.add(new Sample(NOW + MIN, 1500.0));
        list.add(new Sample(NOW - 2 * DAY, Double.NaN));
        HistoryComparison c = HistoryComparison.compute(list, NOW, PressureUnit.HPA);
        assertNotNull(c);
        assertEquals(1, c.previousCount);
        assertEquals(1010.0, c.currentMeanHpa, 0.0001);
        assertEquals(1012.0, c.previousMeanHpa, 0.0001);
    }
}
