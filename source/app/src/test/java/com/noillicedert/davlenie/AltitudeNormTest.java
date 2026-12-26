package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AltitudeNormTest {
    @Test
    public void seaLevelStandardAtmosphereIs_1013_25Hpa() {
        assertEquals(1013.25, AltitudeNorm.standardHpa(0.0), 0.001);
    }

    @Test
    public void altitudeLowersStandardPressure() {
        assertEquals(1002.72, AltitudeNorm.standardHpa(88.0), 0.05);
        assertEquals(995.36, AltitudeNorm.standardHpa(150.0), 0.05);
        assertEquals(898.75, AltitudeNorm.standardHpa(1000.0), 0.05);
        assertTrue(AltitudeNorm.standardHpa(150.0) < AltitudeNorm.standardHpa(0.0));
    }

    @Test
    public void classificationUsesFiveHpaBand() {
        double expected = AltitudeNorm.standardHpa(150.0);
        assertEquals(AltitudeNorm.State.NORMAL, AltitudeNorm.classify(expected + 4.9, 150.0));
        assertEquals(AltitudeNorm.State.NORMAL, AltitudeNorm.classify(expected - 4.9, 150.0));
        assertEquals(AltitudeNorm.State.ABOVE, AltitudeNorm.classify(expected + 5.1, 150.0));
        assertEquals(AltitudeNorm.State.BELOW, AltitudeNorm.classify(expected - 5.1, 150.0));
    }

    @Test
    public void implausibleInputsAreRejected() {
        assertNull(AltitudeNorm.classify(1013.25, Double.NaN));
        assertNull(AltitudeNorm.classify(1013.25, 20_000.0));
        assertNull(AltitudeNorm.classify(Double.NaN, 100.0));
        assertTrue(Double.isNaN(AltitudeNorm.standardHpa(-1000.0)));
    }

}
