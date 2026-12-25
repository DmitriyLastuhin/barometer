package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AlertEvaluatorTest {
    private static TrendSnapshot snap(Double d1, Double d3) {
        return new TrendSnapshot(1_800_000_000_000L, 1013.0,
                1_800_000_000_000L, 1_799_980_000_000L, d1, d3);
    }

    @Test
    public void quietPressureIsNotAnAlert() {
        TrendSnapshot s = snap(-0.79, -1.99);
        assertEquals(AlertState.NONE, AlertEvaluator.evaluate(AlertState.NONE, s,
                Sensitivity.STANDARD, true, true));
    }

    @Test
    public void threeHourFallCrossesWatchAndCriticalThresholds() {
        assertEquals(AlertState.WATCH_FALL, AlertEvaluator.evaluate(AlertState.NONE,
                snap(null, -2.0), Sensitivity.STANDARD, true, true));
        assertEquals(AlertState.CRITICAL_FALL, AlertEvaluator.evaluate(AlertState.NONE,
                snap(null, -4.0), Sensitivity.STANDARD, true, true));
    }

    @Test
    public void hourlyWindowCatchesCriticalFallEarlier() {
        assertEquals(AlertState.CRITICAL_FALL, AlertEvaluator.evaluate(AlertState.NONE,
                snap(-1.5, null), Sensitivity.STANDARD, true, true));
        assertEquals(AlertState.WATCH_FALL, AlertEvaluator.evaluate(AlertState.NONE,
                snap(-0.8, null), Sensitivity.STANDARD, true, true));
    }

    @Test
    public void riseNeedsPermissionAndIsMirrored() {
        assertEquals(AlertState.CRITICAL_RISE, AlertEvaluator.evaluate(AlertState.NONE,
                snap(null, 4.0), Sensitivity.STANDARD, true, true));
        assertEquals(AlertState.NONE, AlertEvaluator.evaluate(AlertState.NONE,
                snap(null, 4.0), Sensitivity.STANDARD, true, false));
    }

    @Test
    public void displayRiseIsAlwaysShownRegardlessOfNotificationPreferences() {
        assertEquals(AlertState.CRITICAL_RISE,
                AlertEvaluator.rawForDisplay(snap(null, 4.0), Sensitivity.STANDARD));
    }

    @Test
    public void criticalAlertHasHysteresis() {
        // 3.5/4 = 0.875 — ещё удерживаем критическую тревогу.
        assertEquals(AlertState.CRITICAL_FALL, AlertEvaluator.evaluate(
                AlertState.CRITICAL_FALL, snap(null, -3.5), Sensitivity.STANDARD, true, true));
        // 3.3/4 = 0.825 < 0.85, но заметное снижение ещё есть.
        assertEquals(AlertState.WATCH_FALL, AlertEvaluator.evaluate(
                AlertState.CRITICAL_FALL, snap(null, -3.3), Sensitivity.STANDARD, true, true));
        // 1.6/2 = 0.8 < 0.85 — тревога снимается.
        assertEquals(AlertState.NONE, AlertEvaluator.evaluate(
                AlertState.CRITICAL_FALL, snap(null, -1.6), Sensitivity.STANDARD, true, true));
    }

    @Test
    public void watchAlertAlsoHasHysteresis() {
        assertEquals(AlertState.WATCH_FALL, AlertEvaluator.evaluate(
                AlertState.WATCH_FALL, snap(null, -1.8), Sensitivity.STANDARD, true, true));
        assertEquals(AlertState.NONE, AlertEvaluator.evaluate(
                AlertState.WATCH_FALL, snap(null, -1.6), Sensitivity.STANDARD, true, true));
    }

    @Test
    public void disablingWatchNotificationsDropsOnlyQuietLevel() {
        assertEquals(AlertState.NONE, AlertEvaluator.evaluate(AlertState.NONE,
                snap(null, -3.0), Sensitivity.STANDARD, false, true));
        assertEquals(AlertState.CRITICAL_FALL, AlertEvaluator.evaluate(AlertState.NONE,
                snap(null, -4.0), Sensitivity.STANDARD, false, true));
    }

    @Test
    public void disablingRiseAlertsClearsExistingRiseState() {
        assertEquals(AlertState.NONE, AlertEvaluator.evaluate(AlertState.CRITICAL_RISE,
                snap(null, 4.5), Sensitivity.STANDARD, true, false));
    }

    @Test
    public void oppositeDirectionCanTakeOver() {
        // Недавний резкий рост сильнее трёхчасового падения.
        assertEquals(AlertState.CRITICAL_RISE, AlertEvaluator.evaluate(
                AlertState.CRITICAL_FALL, snap(2.0, -4.2), Sensitivity.STANDARD, true, true));
    }

    @Test
    public void sensitivityChangesTheSameTrendLevel() {
        TrendSnapshot s = snap(null, -3.0);
        assertEquals(AlertState.CRITICAL_FALL, AlertEvaluator.evaluate(AlertState.NONE,
                s, Sensitivity.HIGH, true, true));
        assertEquals(AlertState.WATCH_FALL, AlertEvaluator.evaluate(AlertState.NONE,
                s, Sensitivity.STANDARD, true, true));
        assertEquals(AlertState.NONE, AlertEvaluator.evaluate(AlertState.NONE,
                s, Sensitivity.STRONG, true, true));
    }

    @Test
    public void noTrendLeavesStateUntouched() {
        assertEquals(AlertState.CRITICAL_FALL, AlertEvaluator.evaluate(
                AlertState.CRITICAL_FALL, snap(null, null), Sensitivity.STANDARD, true, true));
    }
}
