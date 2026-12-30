package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PressureEnginePolicyTest {
    @Test
    public void fifteenMinuteSampleGapUsesScaledVerticalThreshold() {
        double threshold = PressureEngine.verticalJumpThresholdHpa(15L * 60L * 1000L);
        assertEquals(2.625, threshold, 0.0001);
    }

    @Test
    public void denseSampleGapKeepsLowerFloor() {
        assertEquals(0.5, PressureEngine.verticalJumpThresholdHpa(120_000L), 0.0001);
    }

    @Test
    public void normalFifteenMinuteWeatherChangeDoesNotLookLikeElevator() {
        // 1 гПа за 15 минут — быстрое, но погодное падение; это не скачок высоты.
        assertTrue(Math.abs(1.0) < PressureEngine.verticalJumpThresholdHpa(15L * 60L * 1000L));
    }

    @Test
    public void plausibleBarometerRangeAcceptsWeatherAndRejectsZero() {
        assertTrue(PressureEngine.isPlausiblePressure(760.0));
        assertTrue(PressureEngine.isPlausiblePressure(1200.0));
        assertFalse(PressureEngine.isPlausiblePressure(0.0));
        assertFalse(PressureEngine.isPlausiblePressure(Double.NaN));
        assertFalse(PressureEngine.isPlausiblePressure(249.9));
        assertFalse(PressureEngine.isPlausiblePressure(1200.1));
    }
}
