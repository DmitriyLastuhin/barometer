package com.noillicedert.davlenie;

/**
 * Стандартное атмосферное давление для высоты над уровнем моря.
 *
 * Это ориентир международной стандартной атмосферы, а не медицинская норма:
 * реальное давление меняется с погодой. Допуск нужен, чтобы не переключать
 * сообщение от небольшой погрешности высоты и обычного шума датчика.
 */
public final class AltitudeNorm {
    public static final double STANDARD_SEA_LEVEL_HPA = 1013.25;
    public static final double NORMAL_BAND_HPA = 5.0;
    public static final double MIN_ALTITUDE_M = -500.0;
    public static final double MAX_ALTITUDE_M = 9000.0;

    public enum State {
        NORMAL,
        BELOW,
        ABOVE
    }

    private AltitudeNorm() {
    }

    public static boolean isPlausibleAltitude(double altitudeMeters) {
        return Double.isFinite(altitudeMeters)
                && altitudeMeters >= MIN_ALTITUDE_M
                && altitudeMeters <= MAX_ALTITUDE_M;
    }

    /** Давление стандартной атмосферы на высоте, гПа. */
    public static double standardHpa(double altitudeMeters) {
        if (!isPlausibleAltitude(altitudeMeters)) {
            return Double.NaN;
        }
        return STANDARD_SEA_LEVEL_HPA
                * Math.pow(1.0 - 2.25577e-5 * altitudeMeters, 5.25588);
    }

    /** Приводит измеренное на высоте давление к уровню моря, гПа. */
    public static double seaLevelHpa(double stationHpa, double altitudeMeters) {
        if (!Double.isFinite(stationHpa) || stationHpa <= 0.0
                || !isPlausibleAltitude(altitudeMeters)) {
            return Double.NaN;
        }
        double ratio = Math.pow(1.0 - 2.25577e-5 * altitudeMeters, 5.25588);
        if (!Double.isFinite(ratio) || ratio <= 0.0) {
            return Double.NaN;
        }
        return stationHpa / ratio;
    }

    /** Классификация давления, уже приведённого к уровню моря. */
    public static State classifySeaLevel(double seaLevelHpa) {
        if (!Double.isFinite(seaLevelHpa)) {
            return null;
        }
        double deviation = seaLevelHpa - STANDARD_SEA_LEVEL_HPA;
        if (deviation > NORMAL_BAND_HPA) {
            return State.ABOVE;
        }
        if (deviation < -NORMAL_BAND_HPA) {
            return State.BELOW;
        }
        return State.NORMAL;
    }

    /** Классификация давления относительно стандартного для высоты. */
    public static State classify(double actualHpa, double altitudeMeters) {
        return classifySeaLevel(seaLevelHpa(actualHpa, altitudeMeters));
    }
}
