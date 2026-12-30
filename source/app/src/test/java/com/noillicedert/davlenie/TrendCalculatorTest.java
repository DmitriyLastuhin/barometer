package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class TrendCalculatorTest {
    private static final long MIN = 60_000L;
    private static final long HOUR = 60L * MIN;
    private static final long NOW = 1_800_000_000_000L;

    private static List<Sample> series(long durationMs, double changePerHour) {
        List<Sample> list = new ArrayList<>();
        long start = NOW - durationMs;
        for (long t = start; t <= NOW; t += 30_000L) {
            double hours = (t - start) / (double) HOUR;
            list.add(new Sample(t, 1013.0 + changePerHour * hours));
        }
        return list;
    }

    private static List<Sample> sparseSeries(long durationMs, double changePerHour,
                                             long stepMs) {
        List<Sample> list = new ArrayList<>();
        long start = NOW - durationMs;
        for (long t = start; t <= NOW; t += stepMs) {
            double hours = (t - start) / (double) HOUR;
            list.add(new Sample(t, 1013.0 + changePerHour * hours));
        }
        return list;
    }

    @Test
    public void emptyHistoryHasNoReadingOrTrend() {
        TrendSnapshot s = TrendCalculator.compute(new ArrayList<>(), NOW, NOW);
        assertFalse(s.hasReading());
        assertFalse(s.hasAnyTrend());
        assertTrue(Double.isNaN(s.latestHpa));
    }

    @Test
    public void stablePressureGivesZeroChange() {
        List<Sample> list = series(4 * HOUR, 0.0);
        TrendSnapshot s = TrendCalculator.compute(list, list.get(0).timestampMs, NOW);
        assertTrue(s.hasReading());
        assertNotNull(s.delta1h);
        assertNotNull(s.delta3h);
        assertEquals(0.0, s.delta1h, 0.001);
        assertEquals(0.0, s.delta3h, 0.001);
    }

    @Test
    public void fallingPressureIsMinusOnePerHour() {
        List<Sample> list = series(4 * HOUR, -1.0);
        TrendSnapshot s = TrendCalculator.compute(list, list.get(0).timestampMs, NOW);
        // Средние около концов окна сдвинуты на 45 секунд к настоящему.
        assertEquals(-0.9875, s.delta1h, 0.02);
        assertEquals(-2.9875, s.delta3h, 0.02);
    }

    @Test
    public void oneHourOfDataGivesOnlyHourWindow() {
        List<Sample> list = series(HOUR, -1.0);
        TrendSnapshot s = TrendCalculator.compute(list, list.get(0).timestampMs, NOW);
        assertNotNull(s.delta1h);
        assertNull("Для трёхчасового окна данных ещё нет", s.delta3h);
    }

    @Test
    public void shortHistoryIsInsufficient() {
        List<Sample> list = series(30 * MIN, -2.0);
        TrendSnapshot s = TrendCalculator.compute(list, list.get(0).timestampMs, NOW);
        assertTrue(s.hasReading());
        assertNull(s.delta1h);
        assertNull(s.delta3h);
        assertFalse(s.hasAnyTrend());
    }

    @Test
    public void samplesBeforeSegmentStartAreIgnored() {
        List<Sample> list = series(4 * HOUR, -2.0);
        long segmentStart = NOW - 20 * MIN;
        TrendSnapshot s = TrendCalculator.compute(list, segmentStart, NOW);
        assertNull(s.delta1h);
        assertNull(s.delta3h);
    }

    @Test
    public void latestReadingIsKeptEvenWhenTrendIsUnavailable() {
        List<Sample> list = series(30 * MIN, 0.0);
        TrendSnapshot s = TrendCalculator.compute(list, list.get(0).timestampMs, NOW);
        assertEquals(list.get(list.size() - 1).hpa, s.latestHpa, 0.0001);
        assertEquals(NOW, s.latestTimestampMs);
    }

    @Test
    public void fifteenMinuteBackgroundSeriesGivesHourAndThreeHourTrend() {
        List<Sample> list = sparseSeries(4 * HOUR, -1.0, 15 * MIN);
        TrendSnapshot s = TrendCalculator.compute(list, list.get(0).timestampMs, NOW);
        assertEquals(-1.0, s.delta1h, 0.0001);
        assertEquals(-3.0, s.delta3h, 0.0001);
    }

    @Test
    public void sparseNearestSampleToleratesAlarmJitter() {
        List<Sample> list = sparseSeries(4 * HOUR, -1.0, 15 * MIN);
        // Будильник может прийти на пару минут позже. Последний отсчёт —
        // ровно в NOW, а предыдущие сдвинуты на две минуты вперёд.
        for (int i = 0; i < list.size() - 1; i++) {
            Sample old = list.get(i);
            long shifted = old.timestampMs + 2 * MIN;
            double hours = (shifted - (NOW - 4 * HOUR)) / (double) HOUR;
            list.set(i, new Sample(shifted, 1013.0 - hours));
        }
        TrendSnapshot s = TrendCalculator.compute(list, list.get(0).timestampMs, NOW);
        assertNotNull(s.delta1h);
        assertNotNull(s.delta3h);
        assertEquals(-58.0 / 60.0, s.delta1h, 0.02);
        assertEquals(-178.0 / 60.0, s.delta3h, 0.02);
    }

    @Test
    public void irregularBackgroundCadenceGivesHourAndThreeHourTrend() {
        // Реальные промежутки фоновых измерений телефона (секунды назад от
        // последнего показания): от 15 до 26 минут. В этот момент ближайшие
        // к часу и трём часам показания дальше 10 минут от целевого времени.
        long[] agoSeconds = {
                0, 1339, 2914, 4432, 5377, 6325, 7605,
                8506, 9622, 9679, 9707, 9925, 11444, 11472, 11500
        };
        List<Sample> list = new ArrayList<>();
        for (int i = agoSeconds.length - 1; i >= 0; i--) {
            long ago = agoSeconds[i];
            list.add(new Sample(NOW - ago * 1000L, 1013.0 + ago / 3600.0));
        }
        TrendSnapshot s = TrendCalculator.compute(list,
                list.get(0).timestampMs, NOW);
        assertNotNull(s.delta1h);
        assertNotNull(s.delta3h);
        assertEquals(-2914.0 / 3600.0, s.delta1h, 0.02);
        // Около трёхчасового показания лежат три близких отсчёта, поэтому
        // используется их среднее, как и раньше для плотной серии.
        assertEquals(-3.1867, s.delta3h, 0.02);
    }

    @Test
    public void fortyFiveMinutesOfDataIsNotAnHourTrend() {
        List<Sample> list = series(45 * MIN, -2.0);
        TrendSnapshot s = TrendCalculator.compute(list, list.get(0).timestampMs, NOW);
        assertNull(s.delta1h);
        assertNull(s.delta3h);
    }

    @Test
    public void restoredReadingKeepsPressureAndDynamicsOfSavedSeries() {
        // Процесс запущен спустя двое суток после последнего замера.
        // Текущий снимок уже пуст, но последний сохранённый снимок должен
        // вернуть и давление, и обе оценки динамики, рассчитанные на его момент.
        long savedFor = 2L * 24L * HOUR;
        List<Sample> original = series(4 * HOUR, -1.0);
        List<Sample> saved = new ArrayList<>();
        for (Sample sample : original) {
            saved.add(new Sample(sample.timestampMs - savedFor, sample.hpa));
        }
        long segmentStart = saved.get(0).timestampMs;

        TrendSnapshot current = TrendCalculator.compute(saved, segmentStart, NOW);
        assertTrue(current.hasReading());
        assertFalse("В текущем окне после долгого перерыва нет динамики",
                current.hasAnyTrend());

        TrendSnapshot restored = TrendCalculator.restoreLastReading(saved, segmentStart);
        assertTrue(restored.hasReading());
        assertEquals(saved.get(saved.size() - 1).timestampMs, restored.computedAtMs);
        assertEquals(saved.get(saved.size() - 1).timestampMs, restored.latestTimestampMs);
        assertEquals(saved.get(saved.size() - 1).hpa, restored.latestHpa, 0.0001);
        assertNotNull(restored.delta1h);
        assertNotNull(restored.delta3h);
        assertEquals(-0.9875, restored.delta1h, 0.02);
        assertEquals(-2.9875, restored.delta3h, 0.02);
    }

    @Test
    public void restoredReadingRespectsCurrentSeriesBoundary() {
        List<Sample> list = series(4 * HOUR, -2.0);
        long segmentStart = NOW - 20 * MIN;
        TrendSnapshot restored = TrendCalculator.restoreLastReading(list, segmentStart);
        assertTrue(restored.hasReading());
        assertFalse(restored.hasAnyTrend());
    }

    @Test
    public void emptyHistoryHasNothingToRestore() {
        TrendSnapshot restored = TrendCalculator.restoreLastReading(new ArrayList<>(), NOW);
        assertFalse(restored.hasReading());
        assertFalse(restored.hasAnyTrend());
    }
}
