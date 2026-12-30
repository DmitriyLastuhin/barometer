package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.TimeZone;

public class QuietHoursTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private static long at(int hour, int minute, int second) {
        return LocalDateTime.of(2026, 12, 30, hour, minute, second)
                .toInstant(ZoneOffset.UTC).toEpochMilli();
    }

    @Test
    public void overnightQuietHoursStartInclusiveAndEndExclusive() {
        assertFalse(QuietHours.isActive(at(22, 59, 59), true, 23, 7, UTC));
        assertTrue(QuietHours.isActive(at(23, 0, 0), true, 23, 7, UTC));
        assertTrue(QuietHours.isActive(at(0, 0, 0), true, 23, 7, UTC));
        assertTrue(QuietHours.isActive(at(6, 59, 59), true, 23, 7, UTC));
        assertFalse(QuietHours.isActive(at(7, 0, 0), true, 23, 7, UTC));
        assertFalse(QuietHours.isActive(at(15, 30, 0), true, 23, 7, UTC));
    }

    @Test
    public void daytimeQuietHoursWorkWithinOneDay() {
        assertFalse(QuietHours.isActive(at(12, 59, 59), true, 13, 15, UTC));
        assertTrue(QuietHours.isActive(at(13, 0, 0), true, 13, 15, UTC));
        assertTrue(QuietHours.isActive(at(14, 59, 59), true, 13, 15, UTC));
        assertFalse(QuietHours.isActive(at(15, 0, 0), true, 13, 15, UTC));
    }

    @Test
    public void disabledOrEqualOrInvalidBoundsNeverMuteSound() {
        assertFalse(QuietHours.isActive(at(23, 30, 0), false, 23, 7, UTC));
        assertFalse(QuietHours.isActive(at(23, 30, 0), true, 23, 23, UTC));
        assertFalse(QuietHours.isActive(at(23, 30, 0), true, -1, 7, UTC));
        assertFalse(QuietHours.isActive(at(23, 30, 0), true, 23, 24, UTC));
    }

    @Test
    public void hourLabelsUseTwentyFourHourClock() {
        assertEquals("00:00", QuietHours.formatHour(0));
        assertEquals("23:00", QuietHours.formatHour(23));
        assertEquals("23:00–07:00", QuietHours.describe(23, 7));
    }
}
