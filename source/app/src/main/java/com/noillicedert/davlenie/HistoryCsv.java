package com.noillicedert.davlenie;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Локальный экспорт истории в CSV. Файл предназначен для открытия в таблице,
 * поэтому перед заголовком стоит BOM UTF-8, разделитель — точка с запятой,
 * а дробная часть записана через запятую.
 */
public final class HistoryCsv {
    private static final Locale DECIMAL = Locale.forLanguageTag("ru-RU");
    private static final String HEADER =
            "Дата;Время;Давление, гПа;Давление, мм рт. ст.";

    private HistoryCsv() {
    }

    public static String suggestedFileName(long nowMs, TimeZone zone) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        format.setTimeZone(zone);
        return "barometr-istoriya-" + format.format(new Date(nowMs)) + ".csv";
    }

    public static String build(List<Sample> samples, TimeZone zone) {
        StringBuilder out = new StringBuilder();
        out.append('\uFEFF').append(HEADER).append("\r\n");
        if (samples == null || samples.isEmpty()) {
            return out.toString();
        }
        List<Sample> sorted = new ArrayList<>();
        for (Sample sample : samples) {
            if (sample != null && sample.timestampMs > 0L
                    && Double.isFinite(sample.hpa)) {
                sorted.add(sample);
            }
        }
        sorted.sort(Comparator.comparingLong(s -> s.timestampMs));
        SimpleDateFormat format = new SimpleDateFormat("dd.MM.yyyy;HH:mm:ss", Locale.ROOT);
        format.setTimeZone(zone);
        for (Sample sample : sorted) {
            out.append(format.format(new Date(sample.timestampMs)))
                    .append(';')
                    .append(String.format(DECIMAL, "%.2f", sample.hpa))
                    .append(';')
                    .append(String.format(DECIMAL, "%.2f",
                            PressureUnit.MMHG.fromHpa(sample.hpa)))
                    .append("\r\n");
        }
        return out.toString();
    }
}
