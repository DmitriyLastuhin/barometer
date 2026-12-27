package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SensorProbeTest {
    private static final long START_NS = 1_000_000_000L;
    private static final long MS = 1_000_000L;

    @Test
    public void emptyProbeHasNoResponse() {
        SensorProbe probe = new SensorProbe(START_NS);
        assertFalse(probe.hasResponse());
        assertEquals(0, probe.count());
        assertEquals(-1L, probe.firstResponseMs());
        assertEquals(0L, probe.averageIntervalMs());
        assertTrue(Double.isNaN(probe.averageHpa()));
    }

    @Test
    public void singleReadingStoresValueAndResponseTime() {
        SensorProbe probe = new SensorProbe(START_NS);
        probe.add(761.4, START_NS + 120L * MS, 3);
        assertTrue(probe.hasResponse());
        assertEquals(1, probe.count());
        assertEquals(120L, probe.firstResponseMs());
        assertEquals(761.4, probe.averageHpa(), 0.0001);
        assertEquals(761.4, probe.minHpa(), 0.0001);
        assertEquals(761.4, probe.maxHpa(), 0.0001);
    }

    @Test
    public void computesAverageMinimumAndMaximum() {
        SensorProbe probe = new SensorProbe(START_NS);
        probe.add(760.0, START_NS + 100L * MS, 2);
        probe.add(764.0, START_NS + 300L * MS, 2);
        probe.add(758.0, START_NS + 500L * MS, 2);
        assertEquals(3, probe.count());
        assertEquals(760.6667, probe.averageHpa(), 0.0001);
        assertEquals(758.0, probe.minHpa(), 0.0001);
        assertEquals(764.0, probe.maxHpa(), 0.0001);
    }

    @Test
    public void computesAverageIntervalBetweenReadings() {
        SensorProbe probe = new SensorProbe(START_NS);
        probe.add(760.0, START_NS + 120L * MS, 3);
        probe.add(760.1, START_NS + 320L * MS, 3);
        probe.add(760.2, START_NS + 520L * MS, 3);
        assertEquals(200L, probe.averageIntervalMs());
        assertEquals(120L, probe.firstResponseMs());
    }

    @Test
    public void singleReadingHasNoAverageInterval() {
        SensorProbe probe = new SensorProbe(START_NS);
        probe.add(760.0, START_NS + 50L * MS, 3);
        assertEquals(0L, probe.averageIntervalMs());
    }

    @Test
    public void remembersAccuracyFromLastEvent() {
        SensorProbe probe = new SensorProbe(START_NS);
        probe.add(760.0, START_NS + 50L * MS, 2);
        probe.add(760.1, START_NS + 250L * MS, 3);
        assertTrue(probe.hasAccuracy());
        assertEquals(3, probe.accuracy());
    }

    @Test
    public void separateAccuracyCallbackIsKept() {
        SensorProbe probe = new SensorProbe(START_NS);
        probe.setAccuracy(1);
        assertTrue(probe.hasAccuracy());
        assertEquals(1, probe.accuracy());
    }

    @Test
    public void ignoresNonFiniteValuesAndInvalidTimestamp() {
        SensorProbe probe = new SensorProbe(START_NS);
        probe.add(Double.NaN, START_NS + 10L * MS, 3);
        probe.add(Double.POSITIVE_INFINITY, START_NS + 20L * MS, 3);
        probe.add(760.0, 0L, 3);
        assertFalse(probe.hasResponse());
        probe.add(760.0, START_NS + 30L * MS, 3);
        assertEquals(1, probe.count());
    }

    @Test
    public void responseTimeIsNeverNegative() {
        SensorProbe probe = new SensorProbe(START_NS);
        probe.add(760.0, START_NS - 10L * MS, 3);
        assertEquals(0L, probe.firstResponseMs());
    }
}
