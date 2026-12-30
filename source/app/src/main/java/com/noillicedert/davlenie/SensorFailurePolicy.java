package com.noillicedert.davlenie;

/**
 * Правила признака «Датчик не отвечает» для главного экрана и уведомления.
 *
 * Возраст последнего показания сам по себе не отказ. В фоне замеры плановые,
 * примерно раз в 15 минут, и Doze (на Samsung особенно) может отложить
 * будильник на десятки минут. Поэтому постоянное уведомление судит только по
 * явно отмеченному неудачному замеру. Другое дело — открытый главный экран:
 * там слушатель датчика зарегистрирован и события идут каждые несколько секунд,
 * так что две минуты тишины действительно означают отказ.
 */
public final class SensorFailurePolicy {
    private SensorFailurePolicy() {
    }

    /** Ставить ли признак отказа, пока главный экран сам слушает датчик. */
    public static boolean shouldMarkForegroundFailure(boolean sensorRegistered,
                                                      boolean monitoringEnabled,
                                                      long existingFailureAtMs,
                                                      boolean hasReading,
                                                      long readingAgeMs,
                                                      boolean awaitingSensorResponse) {
        return !awaitingSensorResponse
                && sensorRegistered
                && monitoringEnabled
                && existingFailureAtMs == 0L
                && hasReading
                && readingAgeMs > PressureEngine.STALE_AFTER_MS;
    }

    /**
     * Показывать ли в постоянном уведомлении «Датчик не отвечает».
     * Возраст показания сюда намеренно не входит: он не является отказом.
     */
    public static boolean notificationShowsFailure(long sensorFailureAtMs) {
        return sensorFailureAtMs > 0L;
    }
}
