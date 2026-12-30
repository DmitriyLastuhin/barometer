package com.noillicedert.davlenie;

import java.util.List;

/**
 * Среднее давления по времени наблюдения.
 *
 * Простое среднее строк даёт больший вес периодам, когда экран приложения был
 * открыт и датчик писал каждые 28 секунд, чем длительному фону с замером раз
 * в 15–30 минут. Здесь между соседними показаниями давление интерполируется
 * линейно, а интервал времени учитывается в полной мере. Для постоянного
 * давления результат не зависит от частоты замеров; для равномерно
 * меняющегося — совпадает с обычным средним.
 */
public final class PressureAverage {
    private PressureAverage() {
    }

    /**
     * @param orderedSamples показания в хронологическом порядке
     * @return среднее в гПа; при одном показании — оно само, без данных — NaN
     */
    public static double timeWeightedMean(List<Sample> orderedSamples) {
        if (orderedSamples == null || orderedSamples.isEmpty()) {
            return Double.NaN;
        }
        Sample previous = null;
        double integral = 0.0;
        long elapsedMs = 0L;
        for (Sample s : orderedSamples) {
            if (s == null || s.timestampMs <= 0L || !Double.isFinite(s.hpa)) {
                continue;
            }
            if (previous == null) {
                previous = s;
                continue;
            }
            long dt = s.timestampMs - previous.timestampMs;
            if (dt > 0L) {
                integral += (previous.hpa + s.hpa) * 0.5 * dt;
                elapsedMs += dt;
                previous = s;
            } else if (dt == 0L) {
                // Повтор той же миллисекунды не создаёт нулевого интервала;
                // для такой группы достаточно последнего значения.
                previous = s;
            }
        }
        if (previous == null) {
            return Double.NaN;
        }
        return elapsedMs > 0L ? integral / elapsedMs : previous.hpa;
    }
}
