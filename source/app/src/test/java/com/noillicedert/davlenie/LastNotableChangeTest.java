package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class LastNotableChangeTest {
    private static final long MIN = 60_000L;
    private static final long HOUR = 60L * MIN;
    private static final long NOW = 1_800_000_000_000L;
    private static final long STEP = 30_000L;

    private static List<Sample> linear(long durationMs, double changePerHour) {
        List<Sample> list = new ArrayList<>();
        long start = NOW - durationMs;
        for (long t = start; t <= NOW; t += STEP) {
            double hours = (t - start) / (double) HOUR;
            list.add(new Sample(t, 1013.0 + changePerHour * hours));
        }
        return list;
    }

    /** Два раздельных падения через длинное спокойное окно. */
    private static List<Sample> twoEpisodes() {
        List<Sample> list = new ArrayList<>();
        long start = NOW - 12 * HOUR;
        double p = 1013.0;
        for (long t = start; t <= NOW; t += STEP) {
            double hours = (t - start) / (double) HOUR;
            if (hours < 2.0) {
                // спокойно
            } else if (hours < 3.7) {
                p -= 1.2 * (STEP / (double) HOUR);
            } else if (hours < 8.5) {
                // спокойно
            } else if (hours < 10.2) {
                p -= 1.2 * (STEP / (double) HOUR);
            }
            list.add(new Sample(t, p));
        }
        return list;
    }

    /** Независимая сверка: тот же перебор, но через публичный TrendCalculator.compute. */
    private static List<Long> episodeStarts(List<Sample> list, long start,
                                            Sensitivity sensitivity) {
        List<Long> times = new ArrayList<>();
        AlertState state = AlertState.NONE;
        for (Sample s : list) {
            TrendSnapshot snapshot = TrendCalculator.compute(list, start, s.timestampMs);
            if (!snapshot.hasAnyTrend()) {
                continue;
            }
            AlertState next = AlertEvaluator.evaluate(state, snapshot, sensitivity, true, true);
            if (next != state && next != AlertState.NONE
                    && (state == AlertState.NONE || state.direction != next.direction)) {
                times.add(s.timestampMs);
            }
            state = next;
        }
        return times;
    }

    @Test
    public void stablePressureHasNoNotableChange() {
        List<Sample> list = linear(4 * HOUR, 0.0);
        assertNull(LastNotableChange.find(list, list.get(0).timestampMs,
                NOW, Sensitivity.STANDARD));
    }

    @Test
    public void emptyAndShortHistoryHaveNoNotableChange() {
        assertNull(LastNotableChange.find(null, 0L, NOW, Sensitivity.STANDARD));
        assertNull(LastNotableChange.find(new ArrayList<Sample>(), 0L, NOW,
                Sensitivity.STANDARD));
        List<Sample> shortSeries = linear(30 * MIN, -2.0);
        assertNull(LastNotableChange.find(shortSeries, shortSeries.get(0).timestampMs,
                NOW, Sensitivity.STANDARD));
    }

    @Test
    public void oneHourFallIsFoundAtItsOnsetWithHourWindow() {
        List<Sample> list = linear(4 * HOUR, -1.0);
        LastNotableChange c = LastNotableChange.find(list, list.get(0).timestampMs,
                NOW, Sensitivity.STANDARD);
        assertNotNull(c);
        assertEquals(list.get(0).timestampMs + HOUR, c.detectedAtMs);
        assertEquals(1, c.windowHours);
        assertEquals(-0.975, c.deltaHpa, 0.002);
    }

    @Test
    public void escalationDoesNotMoveTheOnsetTime() {
        // Сильное падение: сначала заметное, затем резкое. Момент начала
        // изменения должен остаться тем же, а не сдвигаться на усиление.
        List<Sample> list = linear(4 * HOUR, -3.0);
        Sensitivity sense = Sensitivity.STANDARD;
        LastNotableChange c = LastNotableChange.find(list, list.get(0).timestampMs,
                NOW, sense);
        assertNotNull(c);
        List<Long> expected = episodeStarts(list, list.get(0).timestampMs, sense);
        assertEquals(expected.get(0).longValue(), c.detectedAtMs);
    }

    @Test
    public void secondEpisodeBecomesTheLastChange() {
        List<Sample> list = twoEpisodes();
        long start = list.get(0).timestampMs;
        Sensitivity sense = Sensitivity.STANDARD;
        List<Long> expected = episodeStarts(list, start, sense);
        assertTrue("Синтетическая серия должна содержать два события", expected.size() >= 2);

        LastNotableChange c = LastNotableChange.find(list, start, NOW, sense);
        assertNotNull(c);
        assertEquals(expected.get(expected.size() - 1).longValue(), c.detectedAtMs);
        assertTrue("Последнее событие — падение", c.deltaHpa < 0.0);
        assertEquals(1, c.windowHours);
    }

    @Test
    public void strongSensitivityIgnoresModerateOneHourFall() {
        List<Sample> list = linear(4 * HOUR, -1.0);
        assertNull(LastNotableChange.find(list, list.get(0).timestampMs,
                NOW, Sensitivity.STRONG));
    }

    @Test
    public void samplesBeforeSegmentStartAreIgnored() {
        List<Sample> list = linear(4 * HOUR, -1.0);
        long segmentStart = NOW - 30 * MIN;
        assertNull(LastNotableChange.find(list, segmentStart, NOW, Sensitivity.STANDARD));
    }

    @Test
    public void dataAfterNowIsIgnored() {
        List<Sample> list = linear(4 * HOUR, -1.0);
        long start = list.get(0).timestampMs;
        long cut = start + 90 * MIN;
        LastNotableChange c = LastNotableChange.find(list, start, cut,
                Sensitivity.STANDARD);
        assertNotNull(c);
        assertEquals(start + HOUR, c.detectedAtMs);
        assertTrue(c.detectedAtMs <= cut);
    }

    @Test
    public void truncatedRetentionDoesNotCountMissingHoursAsObserved() {
        // Настоящая серия началась пять часов назад, но более старые записи
        // уже удалены сроком хранения. После обрезки доступно только два часа.
        List<Sample> full = linear(5 * HOUR, -3.0);
        long cutoff = NOW - 2 * HOUR;
        List<Sample> retained = new ArrayList<>();
        for (Sample s : full) {
            if (s.timestampMs >= cutoff) {
                retained.add(s);
            }
        }
        assertTrue(retained.size() > 0);
        LastNotableChange c = LastNotableChange.find(retained,
                full.get(0).timestampMs, NOW, Sensitivity.STANDARD);
        assertNotNull(c);
        assertTrue("Нельзя объявлять часовой тренд раньше часа доступных данных",
                c.detectedAtMs >= retained.get(0).timestampMs + HOUR);
    }
}
