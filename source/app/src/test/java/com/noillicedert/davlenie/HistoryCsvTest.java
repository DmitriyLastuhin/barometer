package com.noillicedert.davlenie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.TimeZone;

public class HistoryCsvTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    @Test
    public void exportSortsReadingsAndContainsBothUnits() {
        String csv = HistoryCsv.build(Arrays.asList(
                new Sample(Instant.parse("2026-12-30T10:20:30Z").toEpochMilli(), 1013.25),
                new Sample(Instant.parse("2026-12-30T09:15:00Z").toEpochMilli(), 1000.0)), UTC);
        String expected = "\uFEFFДата;Время;Давление, гПа;Давление, мм рт. ст.\r\n"
                + "30.12.2026;09:15:00;1000,00;750,06\r\n"
                + "30.12.2026;10:20:30;1013,25;760,00\r\n";
        assertEquals(expected, csv);
        assertTrue(csv.indexOf("09:15:00") < csv.indexOf("10:20:30"));
    }

    @Test
    public void emptyExportStillHasHeaderAndBom() {
        String csv = HistoryCsv.build(Arrays.asList(), UTC);
        assertEquals("\uFEFFДата;Время;Давление, гПа;Давление, мм рт. ст.\r\n", csv);
    }

    @Test
    public void invalidSamplesAreSkipped() {
        String csv = HistoryCsv.build(Arrays.asList(
                null,
                new Sample(0L, 1000.0),
                new Sample(Instant.parse("2026-12-30T09:15:00Z").toEpochMilli(), Double.NaN),
                new Sample(Instant.parse("2026-12-30T09:16:00Z").toEpochMilli(), 1000.0)), UTC);
        assertEquals("\uFEFFДата;Время;Давление, гПа;Давление, мм рт. ст.\r\n"
                + "30.12.2026;09:16:00;1000,00;750,06\r\n", csv);
    }

    @Test
    public void suggestedNameUsesLocalCalendarDate() {
        long ts = Instant.parse("2026-12-30T22:30:00Z").toEpochMilli();
        assertEquals("barometr-istoriya-2026-12-30.csv",
                HistoryCsv.suggestedFileName(ts, UTC));
        assertEquals("barometr-istoriya-2026-12-31.csv",
                HistoryCsv.suggestedFileName(ts, TimeZone.getTimeZone("Europe/Moscow")));
    }
}
