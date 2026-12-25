package com.noillicedert.davlenie;

/**
 * Чистая логика уровней тревоги.
 *
 * Уровни: заметное изменение (watch) и резкое изменение (critical).
 * Гистерезис не даёт уведомлениям дребезжать возле порога: уже показанная
 * тревога держится, пока нормированная величина не опустится до 85% порога.
 */
public final class AlertEvaluator {
    public static final double HYSTERESIS = 0.85;

    private AlertEvaluator() {
    }

    /**
     * @param current состояние, уже показанное пользователю
     * @param snapshot текущие изменения давления
     * @param sense выбранная чувствительность
     * @param watchEnabled показывать ли тихие предварительные уведомления
     * @param riseEnabled показывать ли рост давления
     */
    public static AlertState evaluate(AlertState current, TrendSnapshot snapshot,
                                      Sensitivity sense, boolean watchEnabled,
                                      boolean riseEnabled) {
        if (current == null) {
            current = AlertState.NONE;
        }
        if (snapshot == null || !snapshot.hasAnyTrend()) {
            return current;
        }
        AlertState raw = raw(snapshot, sense, watchEnabled, riseEnabled);
        if ((current == AlertState.CRITICAL_RISE || current == AlertState.WATCH_RISE)
                && !riseEnabled) {
            return raw;
        }
        if (raw.isCritical()
                && (!current.isCritical() || raw.direction != current.direction)) {
            return raw;
        }
        if (current == AlertState.CRITICAL_FALL || current == AlertState.CRITICAL_RISE) {
            double critRatio = criticalRatio(snapshot, sense, current.direction);
            if (critRatio >= HYSTERESIS) {
                return current;
            }
            if (watchEnabled) {
                double watchRatio = watchRatio(snapshot, sense, current.direction);
                if (watchRatio >= HYSTERESIS) {
                    return current.direction < 0
                            ? AlertState.WATCH_FALL : AlertState.WATCH_RISE;
                }
            }
            return raw;
        }
        if (current == AlertState.WATCH_FALL || current == AlertState.WATCH_RISE) {
            if (watchEnabled) {
                double wr = watchRatio(snapshot, sense, current.direction);
                if (wr >= HYSTERESIS) {
                    return current;
                }
            }
            return raw;
        }
        return raw;
    }

    /** Уровень без гистерезиса — для главного экрана, когда наблюдение выключено. */
    public static AlertState rawForDisplay(TrendSnapshot snapshot, Sensitivity sense) {
        if (snapshot == null || !snapshot.hasAnyTrend()) {
            return AlertState.NONE;
        }
        return raw(snapshot, sense, true, true);
    }

    private static AlertState raw(TrendSnapshot s, Sensitivity sense,
                                  boolean watchEnabled, boolean riseEnabled) {
        double fallCrit = criticalRatio(s, sense, -1);
        double riseCrit = riseEnabled ? criticalRatio(s, sense, 1) : 0.0;
        if (fallCrit >= 1.0 || riseCrit >= 1.0) {
            return fallCrit >= riseCrit
                    ? AlertState.CRITICAL_FALL : AlertState.CRITICAL_RISE;
        }
        if (watchEnabled) {
            double fallWatch = watchRatio(s, sense, -1);
            double riseWatch = riseEnabled ? watchRatio(s, sense, 1) : 0.0;
            if (fallWatch >= 1.0 || riseWatch >= 1.0) {
                return fallWatch >= riseWatch
                        ? AlertState.WATCH_FALL : AlertState.WATCH_RISE;
            }
        }
        return AlertState.NONE;
    }

    public static double criticalRatio(TrendSnapshot s, Sensitivity sense, int direction) {
        double best = 0.0;
        if (s.delta1h != null) {
            best = Math.max(best, direction * s.delta1h / sense.critical1h);
        }
        if (s.delta3h != null) {
            best = Math.max(best, direction * s.delta3h / sense.critical3h);
        }
        return best;
    }

    public static double watchRatio(TrendSnapshot s, Sensitivity sense, int direction) {
        double best = 0.0;
        if (s.delta1h != null) {
            best = Math.max(best, direction * s.delta1h / sense.watch1h);
        }
        if (s.delta3h != null) {
            best = Math.max(best, direction * s.delta3h / sense.watch3h);
        }
        return best;
    }
}
