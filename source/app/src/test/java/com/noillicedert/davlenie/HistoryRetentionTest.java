package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HistoryRetentionTest {
    @Test
    public void retentionOffersSevenThirtyAndNinetyDays() {
        assertEquals(7L * 24 * 60 * 60 * 1000, HistoryRetention.DAYS_7.windowMs());
        assertEquals(30L * 24 * 60 * 60 * 1000, HistoryRetention.DAYS_30.windowMs());
        assertEquals(90L * 24 * 60 * 60 * 1000, HistoryRetention.DAYS_90.windowMs());
    }

    @Test
    public void storedDaysMapToKnownChoicesAndUnknownFallsBackToSeven() {
        assertEquals(HistoryRetention.DAYS_7, HistoryRetention.fromDays(7));
        assertEquals(HistoryRetention.DAYS_30, HistoryRetention.fromDays(30));
        assertEquals(HistoryRetention.DAYS_90, HistoryRetention.fromDays(90));
        assertEquals(HistoryRetention.DAYS_7, HistoryRetention.fromDays(0));
        assertEquals(HistoryRetention.DAYS_7, HistoryRetention.fromDays(365));
    }
}
