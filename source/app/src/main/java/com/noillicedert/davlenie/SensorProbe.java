package com.noillicedert.davlenie;

/**
 * Накопитель результатов короткой проверки барометра.
 *
 * Времена передаются в наносекундах от одного источника
 * (SystemClock.elapsedRealtimeNanos() и SensorEvent.timestamp), поэтому
 * результат не зависит от перевода часов. Класс не знает Android-типов и
 * покрыт обычными JUnit-тестами.
 */
public final class SensorProbe {
    private static final int NO_ACCURACY = Integer.MIN_VALUE;

    private final long startedAtNanos;
    private int count;
    private double sumHpa;
    private double minHpa = Double.NaN;
    private double maxHpa = Double.NaN;
    private long firstAtNanos;
    private long lastAtNanos;
    private int accuracy = NO_ACCURACY;

    public SensorProbe(long startedAtNanos) {
        this.startedAtNanos = startedAtNanos;
    }

    /** Добавляет показание; некорректные значения и время не учитываются. */
    public void add(double hpa, long timestampNanos, int accuracy) {
        if (!Double.isFinite(hpa) || timestampNanos <= 0L) {
            return;
        }
        if (count == 0) {
            minHpa = hpa;
            maxHpa = hpa;
            firstAtNanos = timestampNanos;
        } else {
            minHpa = Math.min(minHpa, hpa);
            maxHpa = Math.max(maxHpa, hpa);
        }
        count++;
        sumHpa += hpa;
        lastAtNanos = timestampNanos;
        this.accuracy = accuracy;
    }

    /** Оценка точности приходит и отдельным событием onAccuracyChanged. */
    public void setAccuracy(int accuracy) {
        this.accuracy = accuracy;
    }

    public int count() {
        return count;
    }

    public boolean hasResponse() {
        return count > 0;
    }

    public double averageHpa() {
        return count == 0 ? Double.NaN : sumHpa / count;
    }

    public double minHpa() {
        return minHpa;
    }

    public double maxHpa() {
        return maxHpa;
    }

    /** Миллисекунды от запуска проверки до первого показания; -1 — ответа не было. */
    public long firstResponseMs() {
        if (count == 0) {
            return -1L;
        }
        return Math.max(0L, (firstAtNanos - startedAtNanos) / 1_000_000L);
    }

    /** Средний интервал между показаниями; для 0–1 показания — 0. */
    public long averageIntervalMs() {
        if (count < 2) {
            return 0L;
        }
        long spanNanos = lastAtNanos - firstAtNanos;
        if (spanNanos <= 0L) {
            return 0L;
        }
        return spanNanos / 1_000_000L / (count - 1);
    }

    public boolean hasAccuracy() {
        return accuracy != NO_ACCURACY;
    }

    public int accuracy() {
        return accuracy;
    }
}
