package com.noillicedert.davlenie;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SensorFailurePolicyTest {
    private static final long TWO_MINUTES = 2L * 60L * 1000L;
    private static final long FIFTEEN_MINUTES = 15L * 60L * 1000L;

    @Test
    public void oldReadingWithoutFailedSampleIsNotNotificationFailure() {
        // Обычный фон: прошло 15 минут между замерами, отказа не было.
        assertFalse(SensorFailurePolicy.notificationShowsFailure(0L));
    }

    @Test
    public void failedSampleMarksNotificationFailure() {
        assertTrue(SensorFailurePolicy.notificationShowsFailure(123_456L));
    }

    @Test
    public void foregroundSilenceWhileListeningIsFailure() {
        assertTrue(SensorFailurePolicy.shouldMarkForegroundFailure(
                true, true, 0L, true, TWO_MINUTES + 1L, false));
    }

    @Test
    public void pausedScreenWithOldReadingIsNotForegroundFailure() {
        // Активность на паузе: слушателя нет, показание просто ждёт будильник.
        assertFalse(SensorFailurePolicy.shouldMarkForegroundFailure(
                false, true, 0L, true, FIFTEEN_MINUTES, false));
    }

    @Test
    public void disabledMonitoringDoesNotMarkFailure() {
        assertFalse(SensorFailurePolicy.shouldMarkForegroundFailure(
                true, false, 0L, true, FIFTEEN_MINUTES, false));
    }

    @Test
    public void freshForegroundReadingIsNotFailure() {
        assertFalse(SensorFailurePolicy.shouldMarkForegroundFailure(
                true, true, 0L, true, 30_000L, false));
    }

    @Test
    public void alreadyMarkedFailureIsNotMarkedAgain() {
        assertFalse(SensorFailurePolicy.shouldMarkForegroundFailure(
                true, true, 999_000L, true, FIFTEEN_MINUTES, false));
    }

    @Test
    public void noReadingAtAllIsNotForegroundFailure() {
        assertFalse(SensorFailurePolicy.shouldMarkForegroundFailure(
                true, true, 0L, false, Long.MAX_VALUE, false));
    }

    @Test
    public void restoredOldSnapshotBeforeSensorReplyIsNotFailure() {
        assertFalse(SensorFailurePolicy.shouldMarkForegroundFailure(
                true, true, 0L, true, TWO_MINUTES + 1L, true));
        assertFalse(SensorFailurePolicy.shouldMarkForegroundFailure(
                true, true, 0L, true, Long.MAX_VALUE, true));
    }
}
