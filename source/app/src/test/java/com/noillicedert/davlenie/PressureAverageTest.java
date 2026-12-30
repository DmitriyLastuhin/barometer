package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class PressureAverageTest {
    private static final long MIN = 60_000L;
    private static final long BASE = 1_800_000_000_000L;

    @Test
    public void noDataGivesNotANumberAndSingleReadingIsItsOwnAverage() {
        assertTrue(Double.isNaN(PressureAverage.timeWeightedMean(null)));
        assertTrue(Double.isNaN(PressureAverage.timeWeightedMean(
                new ArrayList<Sample>())));
        assertEquals(1012.5, PressureAverage.timeWeightedMean(
                Collections.singletonList(new Sample(BASE, 1012.5))), 0.0);
    }

    @Test
    public void constantPressureDoesNotDependOnSamplingFrequency() {
        List<Sample> dense = new ArrayList<>();
        for (long t = BASE; t <= BASE + 20 * MIN; t += 28_000L) {
            dense.add(new Sample(t, 1011.0));
        }
        List<Sample> sparse = Arrays.asList(
                new Sample(BASE, 1011.0),
                new Sample(BASE + 20 * MIN, 1011.0));
        assertEquals(1011.0, PressureAverage.timeWeightedMean(dense), 0.000001);
        assertEquals(1011.0, PressureAverage.timeWeightedMean(sparse), 0.000001);
    }

    @Test
    public void shortDensePartDoesNotOutweighLongSparsePart() {
        // Первый час 1010, затем 23 часа 1014: по времени среднее должно быть
        // ближе к 1014, хотя строк 1010 намного больше.
        List<Sample> list = new ArrayList<>();
        for (long t = BASE; t <= BASE + 60 * MIN; t += 28_000L) {
            list.add(new Sample(t, 1010.0));
        }
        for (long t = BASE + 75 * MIN; t <= BASE + 24 * 60 * MIN; t += 15 * MIN) {
            list.add(new Sample(t, 1014.0));
        }
        double avg = PressureAverage.timeWeightedMean(list);
        assertTrue("Вес короткого плотного участка не должен преобладать", avg > 1013.7);
        assertTrue(avg < 1014.0);
    }

    @Test
    public void linearRiseWithUnevenIntervalsMatchesTimeAverage() {
        List<Sample> list = Arrays.asList(
                new Sample(BASE, 1010.0),
                new Sample(BASE + MIN, 1012.0),
                new Sample(BASE + 31 * MIN, 1014.0));
        // 1 минута со средним 1011 и 30 минут со средним 1013.
        assertEquals((1011.0 * 1.0 + 1013.0 * 30.0) / 31.0,
                PressureAverage.timeWeightedMean(list), 0.000001);
    }

    @Test
    public void invalidReadingsAreIgnored() {
        List<Sample> list = Arrays.asList(
                new Sample(BASE, 1010.0),
                new Sample(BASE + 10 * MIN, Double.NaN),
                new Sample(BASE + 20 * MIN, 1014.0));
        assertEquals(1012.0, PressureAverage.timeWeightedMean(list), 0.000001);
    }
}
