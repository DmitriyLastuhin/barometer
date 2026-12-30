package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;
import java.util.TimeZone;

public class AlertJournalTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final long TS = Instant.parse("2026-12-30T09:20:00Z").toEpochMilli();

    @Test
    public void watchEventExplainsThatItWasQuiet() {
        AlertRecord record = new AlertRecord(TS, AlertState.WATCH_FALL,
                "Давление заметно снижается",
                "Минус 3,0 мм рт. ст. за три часа. Возможны осадки.", false);
        assertEquals("30 декабря, 09:20. Заметное, тихое изменение. Без звука.\n"
                + "Давление заметно снижается. "
                + "Минус 3,0 мм рт. ст. за три часа. Возможны осадки.", AlertJournal.describe(record, UTC));
        assertTrue(AlertJournal.describe(record, UTC).contains("тихое"));
    }

    @Test
    public void criticalEventRecordsWhetherSoundWasRequested() {
        AlertRecord loud = new AlertRecord(TS, AlertState.CRITICAL_FALL,
                "Резкое падение давления", "Минус 5,0 мм рт. ст. за час.", true);
        AlertRecord quiet = new AlertRecord(TS, AlertState.CRITICAL_FALL,
                "Резкое падение давления", "Минус 5,0 мм рт. ст. за час.", false);
        assertTrue(AlertJournal.describe(loud, UTC).contains("Резкое изменение."));
        assertTrue(AlertJournal.describe(loud, UTC).contains("Звуковой сигнал разрешён."));
        assertTrue(AlertJournal.describe(quiet, UTC).contains("Звуковой сигнал не запрошен."));
        assertFalse(AlertJournal.describe(quiet, UTC).contains("разрешён"));
    }

    @Test
    public void missingTerminalPunctuationIsAddedAndEmptyBodyOmitted() {
        AlertRecord record = new AlertRecord(TS, AlertState.WATCH_RISE,
                "Давление заметно растёт", "", false);
        assertEquals("30 декабря, 09:20. Заметное, тихое изменение. Без звука.\n"
                + "Давление заметно растёт.", AlertJournal.describe(record, UTC));
    }

    @Test
    public void timestampUsesSuppliedTimeZone() {
        AlertRecord record = new AlertRecord(TS, AlertState.WATCH_FALL,
                "Заголовок", "", false);
        String moscow = AlertJournal.describe(record, TimeZone.getTimeZone("Europe/Moscow"));
        assertTrue(moscow.startsWith("30 декабря, 12:20. "));
    }
}
