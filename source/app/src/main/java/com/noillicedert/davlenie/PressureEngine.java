package com.noillicedert.davlenie;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * Единый процессор показаний для экрана и фоновой службы.
 *
 * Он принимает данные только из Sensor.TYPE_PRESSURE (вызывающие классы читают
 * именно этот датчик), сохраняет историю, считает тенденцию и меняет состояние
 * тревоги. При изменении высоты старые точки отделяются от новой погодной
 * тенденции: короткий скачок давления в лифте не должен звучать как шторм.
 */
public final class PressureEngine {
    public static final long RECORD_INTERVAL_MS = 28_000L;
    /**
     * Сколько датчик может молчать, пока приложение слушает его на переднем
     * плане (главный экран открыт). В фоне замеры плановые, раз в 15 минут, и
     * Doze может их отложить, поэтому к постоянному уведомлению этот порог не
     * применяется: там отказ отмечается только неудачным замером.
     */
    public static final long STALE_AFTER_MS = 2L * 60L * 1000L;
    // В фоне показания приходят раз в 15 минут. Разрывом считаем пропуск
    // нескольких плановых проверок подряд, а не обычный пятнадцатиминутный шаг.
    public static final long GAP_RESET_MS = 60L * 60L * 1000L;
    public static final long KEEP_IN_MEMORY_MS = 6L * 60L * 60L * 1000L;
    /** Прежний минимальный срок; фактический теперь выбирается в настройках. */
    public static final long DB_RETENTION_MS = HistoryRetention.DAYS_7.windowMs();
    public static final long SOUND_COOLDOWN_MS = 20L * 60L * 1000L;
    public static final double VERTICAL_JUMP_2MIN_HPA = 0.35;
    public static final double VERTICAL_JUMP_3MIN_HPA = 0.5;

    private static volatile PressureEngine instance;

    private final Context app;
    private final PressureDb db;
    private final List<Sample> samples = new ArrayList<>();
    private long segmentStartMs;
    private long lastRecordedMs;
    private long lastPruneMs;
    private AlertState alertState = AlertState.NONE;
    private boolean monitoringActive = false;
    /**
     * Снимок сохранённой серии на момент её последнего показания. Показывается
     * до первого ответа датчика после запуска процесса; не участвует в тревогах.
     */
    private TrendSnapshot restoredSnapshot;

    private PressureEngine(Context c) {
        app = c.getApplicationContext();
        db = PressureDb.get(app);
        loadState();
    }

    public static PressureEngine get(Context c) {
        PressureEngine local = instance;
        if (local == null) {
            synchronized (PressureEngine.class) {
                local = instance;
                if (local == null) {
                    local = new PressureEngine(c.getApplicationContext());
                    instance = local;
                }
            }
        }
        return local;
    }

    private void loadState() {
        long now = System.currentTimeMillis();
        long retentionMs = Prefs.getHistoryRetention(app).windowMs();
        // Загружаем окно истории, заканчивающееся последним сохранённым
        // показанием. Телефон мог быть выключен дольше шести часов, но
        // показание и его динамика всё ещё лежат в истории и должны сразу
        // вернуться на экран, не дожидаясь нового события барометра.
        Sample latest = db.loadLatest(now - retentionMs, now + 60_000L);
        List<Sample> loaded = latest == null ? new ArrayList<>()
                : db.loadSince(latest.timestampMs - KEEP_IN_MEMORY_MS);
        for (Sample s : loaded) {
            if (s.timestampMs <= now + 60_000L
                    && (latest == null || s.timestampMs <= latest.timestampMs)) {
                samples.add(s);
            }
        }
        lastPruneMs = Prefs.getLastPrune(app);
        alertState = Prefs.getAlertState(app);
        if (samples.isEmpty()) {
            lastRecordedMs = 0L;
            segmentStartMs = now;
            restoredSnapshot = null;
            Prefs.setSegmentStart(app, now);
            resetAlertStateOnly();
        } else {
            lastRecordedMs = samples.get(samples.size() - 1).timestampMs;
            boolean longGap = now - lastRecordedMs > GAP_RESET_MS;
            long storedStart = Prefs.getSegmentStart(app);
            long restoredStart;
            if (storedStart <= 0L || storedStart > lastRecordedMs) {
                restoredStart = samples.get(0).timestampMs;
            } else {
                restoredStart = storedStart;
            }
            restoredSnapshot = TrendCalculator.restoreLastReading(samples, restoredStart);
            if (longGap) {
                segmentStartMs = now;
                Prefs.setSegmentStart(app, now);
                resetAlertStateOnly();
            } else if (storedStart <= 0L || storedStart > lastRecordedMs) {
                segmentStartMs = restoredStart;
                Prefs.setSegmentStart(app, segmentStartMs);
            } else {
                segmentStartMs = storedStart;
            }
        }
        if (now - lastPruneMs > 60L * 60L * 1000L) {
            db.deleteBefore(now - retentionMs);
            lastPruneMs = now;
            Prefs.setLastPrune(app, now);
        }
    }

    /** Допустимое для встроенного барометра атмосферное давление, гПа. */
    static boolean isPlausiblePressure(double hpa) {
        return Double.isFinite(hpa) && hpa >= 250.0 && hpa <= 1200.0;
    }

    /**
     * Принимает показание встроенного барометра. Значение в гПа.
     * Слишком частые вызовы (например, из активности и службы одновременно)
     * отбрасываются; в историю попадает примерно одно показание в 30 секунд.
     */
    public boolean acceptReading(double hpa, long nowMs) {
        if (!isPlausiblePressure(hpa)) {
            return false;
        }
        long now = nowMs > 0L ? nowMs : System.currentTimeMillis();
        synchronized (this) {
            // Датчик ответил допустимым значением: дальше экран показывает
            // текущее состояние, а не только историю до перезагрузки.
            restoredSnapshot = null;
            // Любое корректное показание доказывает, что датчик отвечает.
            boolean failureCleared = Prefs.getSensorFailureAt(app) > 0L;
            if (failureCleared) {
                Prefs.clearSensorFailure(app);
            }
            if (lastRecordedMs > 0L) {
                long elapsed = now - lastRecordedMs;
                if (elapsed < 0L || elapsed < RECORD_INTERVAL_MS) {
                    if (failureCleared) {
                        PressureMonitorService.refreshMonitorNotification(app);
                    }
                    return false;
                }
            }
            boolean longGap = lastRecordedMs > 0L && now - lastRecordedMs > GAP_RESET_MS;
            boolean newSegment = false;
            if (lastRecordedMs == 0L || longGap) {
                newSegment = true;
                segmentStartMs = now;
            } else {
                // Погодное давление не меняется на 0,35 гПа за две минуты.
                Double ref2min = valueNear(now - 120_000L, 65_000L);
                if (ref2min != null && Math.abs(hpa - ref2min) >= VERTICAL_JUMP_2MIN_HPA) {
                    newSegment = true;
                } else if (now - lastRecordedMs > 180_000L) {
                    Sample last = samples.get(samples.size() - 1);
                    if (Math.abs(hpa - last.hpa)
                            >= verticalJumpThresholdHpa(now - lastRecordedMs)) {
                        newSegment = true;
                    }
                }
                if (newSegment) {
                    segmentStartMs = now;
                }
            }
            if (longGap) {
                resetAlertStateOnly();
            }
            Sample sample = new Sample(now, hpa);
            samples.add(sample);
            lastRecordedMs = now;
            if (newSegment) {
                Prefs.setSegmentStart(app, segmentStartMs);
                // После резкого изменения высоты старые точки больше не
                // участвуют в тренде. Держать при этом прежнюю тревогу нельзя:
                // она относилась к давлению на другой высоте и до следующего
                // часового окна противоречила бы строке «Последнее заметное
                // изменение», которая уже начинает новую серию с чистого листа.
                resetAlertStateOnly();
            }
            db.insert(now, hpa);

            int remove = 0;
            while (remove < samples.size() - 1
                    && samples.get(remove).timestampMs < now - KEEP_IN_MEMORY_MS) {
                remove++;
            }
            if (remove > 0) {
                samples.subList(0, remove).clear();
            }
            if (now - lastPruneMs > 60L * 60L * 1000L) {
                db.deleteBefore(now - Prefs.getHistoryRetention(app).windowMs());
                lastPruneMs = now;
                Prefs.setLastPrune(app, now);
            }
            if (monitoringActive) {
                evaluateAndNotify(now);
            }
            if (monitoringActive || failureCleared) {
                PressureMonitorService.refreshMonitorNotification(app);
            }
            return true;
        }
    }

    /**
     * Порог для скачка высоты. При частых показаниях он прежний, а при
     * пятнадцатиминутном фоновом шаге растёт пропорционально времени, иначе
     * обычное быстрое изменение погоды ошибочно считалось бы лифтом.
     */
    static double verticalJumpThresholdHpa(long gapMs) {
        double proportional = VERTICAL_JUMP_2MIN_HPA * Math.max(0L, gapMs) / 120_000.0;
        return Math.max(VERTICAL_JUMP_3MIN_HPA, proportional);
    }

    public synchronized TrendSnapshot getSnapshot(long nowMs) {
        return TrendCalculator.compute(samples, segmentStartMs, nowMs);
    }

    /**
     * Последний снимок сохранённой серии — для первого кадра после запуска
     * процесса. После первого допустимого показания возвращается текущий снимок.
     */
    public synchronized TrendSnapshot getRestoredSnapshot(long nowMs) {
        return restoredSnapshot != null ? restoredSnapshot : getSnapshot(nowMs);
    }

    public synchronized AlertState getDisplayState(long nowMs, boolean useRawWhenInactive) {
        if (monitoringActive || !useRawWhenInactive) {
            return alertState;
        }
        return AlertEvaluator.rawForDisplay(getSnapshot(nowMs), Prefs.getSensitivity(app));
    }

    public synchronized boolean isMonitoringActive() {
        return monitoringActive;
    }

    public synchronized void startMonitoringSession() {
        if (monitoringActive) {
            return;
        }
        long now = System.currentTimeMillis();
        if (lastRecordedMs > 0L && now - lastRecordedMs > GAP_RESET_MS) {
            segmentStartMs = now;
            Prefs.setSegmentStart(app, now);
            resetAlertStateOnly();
        }
        monitoringActive = true;
        if (alertState != AlertState.NONE) {
            String title = Prefs.getAlertTitle(app);
            String body = Prefs.getAlertBody(app);
            if (title.isEmpty() || body.isEmpty()) {
                TrendSnapshot snapshot = TrendCalculator.compute(samples, segmentStartMs, now);
                Sensitivity sensitivity = Prefs.getSensitivity(app);
                title = AlertTexts.title(app, alertState);
                body = AlertTexts.body(app, alertState, snapshot, sensitivity);
                Prefs.setAlertMessage(app, title, body);
            }
            // После перезапуска процесса возвращаем текущую тревогу без повторного звука.
            NotificationHelper.showAlert(app, alertState, title, body, false);
        }
        // Если именно сейчас включают наблюдение во время уже начавшегося
        // изменения, не ждём следующий 30-секундный отсчёт: оцениваем
        // недавнюю историю сразу. Совсем старые данные не используем.
        if (lastRecordedMs > 0L && now - lastRecordedMs <= 120_000L) {
            evaluateAndNotify(now);
        }
    }

    public synchronized void stopMonitoringSession() {
        monitoringActive = false;
        Prefs.clearSensorFailure(app);
        resetAlertStateOnly();
        NotificationHelper.cancelAlert(app);
    }

    /**
     * Пересчитывает текст уже показанной тревоги после смены единиц.
     * Уведомление обновляется без звука; пороги и состояние тревоги не меняются.
     */
    public synchronized void refreshAlertTextForCurrentUnits() {
        if (!monitoringActive || alertState == AlertState.NONE) {
            return;
        }
        long now = System.currentTimeMillis();
        TrendSnapshot snapshot = TrendCalculator.compute(samples, segmentStartMs, now);
        if (!snapshot.hasAnyTrend()) {
            return;
        }
        Sensitivity sensitivity = Prefs.getSensitivity(app);
        String title = AlertTexts.title(app, alertState);
        String body = AlertTexts.body(app, alertState, snapshot, sensitivity);
        Prefs.setAlertMessage(app, title, body);
        NotificationHelper.showAlert(app, alertState, title, body, false);
    }

    public synchronized void clearHistory() {
        db.clear();
        samples.clear();
        lastRecordedMs = 0L;
        restoredSnapshot = null;
        segmentStartMs = System.currentTimeMillis();
        Prefs.setSegmentStart(app, segmentStartMs);
        resetAlertStateOnly();
        Prefs.setLastSoundAt(app, 0L);
        NotificationHelper.cancelAlert(app);
        PressureMonitorService.refreshMonitorNotification(app);
    }

    /**
     * Меняет срок хранения. Удлинение сохраняет всё, что ещё есть на диске;
     * сокращение сразу удаляет более старые показания. Уже удалённые записи
     * при последующем удлинении, разумеется, не восстанавливаются.
     */
    public synchronized void setHistoryRetention(HistoryRetention retention) {
        HistoryRetention safe = retention == null ? HistoryRetention.DAYS_7 : retention;
        Prefs.setHistoryRetention(app, safe);
        long now = System.currentTimeMillis();
        long cutoff = now - safe.windowMs();
        db.deleteBefore(cutoff);
        lastPruneMs = now;
        Prefs.setLastPrune(app, now);
        if (lastRecordedMs > 0L && lastRecordedMs < cutoff) {
            samples.clear();
            lastRecordedMs = 0L;
            restoredSnapshot = null;
            segmentStartMs = now;
            Prefs.setSegmentStart(app, now);
            resetAlertStateOnly();
        }
    }

    private void evaluateAndNotify(long now) {
        TrendSnapshot snapshot = TrendCalculator.compute(samples, segmentStartMs, now);
        // Пока для этой серии ещё нет часового окна, не придумываем новую
        // тревогу. Новая серия (после скачка высоты или долгого разрыва)
        // начинается с AlertState.NONE и старую тревогу не наследует.
        if (!snapshot.hasAnyTrend()) {
            return;
        }
        Sensitivity sensitivity = Prefs.getSensitivity(app);
        AlertState next = AlertEvaluator.evaluate(alertState, snapshot, sensitivity,
                Prefs.isWatchEnabled(app), Prefs.isRiseEnabled(app));
        if (next == alertState) {
            return;
        }
        AlertState old = alertState;
        alertState = next;
        Prefs.setAlertState(app, next);
        if (next == AlertState.NONE) {
            Prefs.clearAlertMessage(app);
            NotificationHelper.cancelAlert(app);
            return;
        }
        String title = AlertTexts.title(app, next);
        String body = AlertTexts.body(app, next, snapshot, sensitivity);
        Prefs.setAlertMessage(app, title, body);

        boolean withSound = false;
        boolean quietNow = QuietHours.isActive(now,
                Prefs.isQuietHoursEnabled(app),
                Prefs.getQuietHoursStartHour(app), Prefs.getQuietHoursEndHour(app),
                TimeZone.getDefault());
        if (next.isCritical() && !old.isCritical()) {
            long lastSound = Prefs.getLastSoundAt(app);
            if (!quietNow && Prefs.isSoundEnabled(app)
                    && now - lastSound >= SOUND_COOLDOWN_MS) {
                withSound = true;
                Prefs.setLastSoundAt(app, now);
            }
        } else if (next.isCritical() && old.direction != next.direction) {
            long lastSound = Prefs.getLastSoundAt(app);
            if (!quietNow && Prefs.isSoundEnabled(app)
                    && now - lastSound >= SOUND_COOLDOWN_MS) {
                withSound = true;
                Prefs.setLastSoundAt(app, now);
            }
        }
        // В журнал попадает только новое фактически показанное предупреждение.
        // withSound — решение приложения запросить звук; система всё ещё может
        // заглушить его в беззвучном режиме или режиме «Не беспокоить».
        db.insertAlert(now, next, title, body, withSound);
        NotificationHelper.showAlert(app, next, title, body, withSound);
    }

    private Double valueNear(long targetMs, long toleranceMs) {
        Sample best = null;
        long bestDiff = Long.MAX_VALUE;
        for (int i = samples.size() - 1; i >= 0; i--) {
            Sample s = samples.get(i);
            long diff = Math.abs(s.timestampMs - targetMs);
            if (diff <= toleranceMs && diff < bestDiff) {
                best = s;
                bestDiff = diff;
            }
            if (s.timestampMs < targetMs - toleranceMs) {
                break;
            }
        }
        return best == null ? null : best.hpa;
    }

    private void resetAlertStateOnly() {
        alertState = AlertState.NONE;
        Prefs.resetAlertState(app);
        NotificationHelper.cancelAlert(app);
    }
}
