package com.noillicedert.davlenie;

import android.content.Context;

import java.util.Locale;

/** Тексты для экрана и шторки. Короткие, без собственной озвучки. */
public final class AlertTexts {
    private static final Locale RU = Locale.forLanguageTag("ru-RU");

    private AlertTexts() {
    }

    public static String formatNumber(Context context, double value) {
        String s = String.format(RU, "%.1f", Math.abs(value));
        return s.replace('.', ',');
    }

    /** Число и короткое обозначение единицы: «769,2 мм рт. ст.» или «1025,5 гПа». */
    public static String valueWithUnit(Context context, double valueHpa) {
        PressureUnit unit = Prefs.getPressureUnit(context);
        return context.getString(R.string.pressure_value,
                formatNumber(context, unit.fromHpa(valueHpa)),
                context.getString(unit.shortLabelRes));
    }

    /** То же для длинной озвучки TalkBack: «…миллиметра ртутного столба». */
    public static String valueSpoken(Context context, double valueHpa) {
        PressureUnit unit = Prefs.getPressureUnit(context);
        return context.getString(R.string.pressure_value,
                formatNumber(context, unit.fromHpa(valueHpa)),
                context.getString(unit.spokenLabelRes));
    }

    /** Число с единицей как законченная фраза; не удваивает точку в «мм рт. ст.». */
    public static String sentenceValue(Context context, double valueHpa) {
        String text = valueWithUnit(context, valueHpa);
        return text.endsWith(".") ? text : text + ".";
    }

    /** Знаковое изменение в выбранной единице: «Плюс 3,3 мм рт. ст.» и т. п. */
    public static String signedDelta(Context context, double delta) {
        PressureUnit unit = Prefs.getPressureUnit(context);
        if (unit.roundsToZeroTenths(delta)) {
            return context.getString(R.string.trend_no_change);
        }
        String amount = formatNumber(context, unit.fromHpa(delta));
        return context.getString(delta < 0 ? R.string.trend_minus : R.string.trend_plus,
                amount, context.getString(unit.shortLabelRes));
    }

    /** То же как законченная фраза: не удваивает точку после «мм рт. ст.». */
    public static String sentenceDelta(Context context, double delta) {
        String text = signedDelta(context, delta);
        return text.endsWith(".") ? text : text + ".";
    }

    public static String mainTrendHour(Context c, Double delta) {
        return mainTrendHour(c, delta, null);
    }

    /** Текст для экрана; null или мало истории — просто значение без сравнения. */
    public static String mainTrendHour(Context c, Double delta, TrendClimatology climate) {
        if (delta == null) {
            return c.getString(R.string.trend_hour_insufficient);
        }
        if (climate != null) {
            double typical = climate.typicalMagnitude1hHpa();
            int relation = climate.typicalRelation1h(delta, Prefs.getPressureUnit(c));
            if (Double.isFinite(typical)
                    && relation != TrendClimatology.RELATION_UNAVAILABLE) {
                return c.getString(R.string.trend_hour_typical,
                        sentenceDelta(c, delta), sentenceValue(c, typical),
                        typicalRelationText(c, relation));
            }
        }
        return c.getString(R.string.trend_hour_value, sentenceDelta(c, delta));
    }

    public static String mainTrendThreeHours(Context c, Double delta) {
        return mainTrendThreeHours(c, delta, null);
    }

    public static String mainTrendThreeHours(Context c, Double delta,
                                             TrendClimatology climate) {
        if (delta == null) {
            return c.getString(R.string.trend_three_hours_insufficient);
        }
        if (climate != null) {
            double typical = climate.typicalMagnitude3hHpa();
            int relation = climate.typicalRelation3h(delta, Prefs.getPressureUnit(c));
            if (Double.isFinite(typical)
                    && relation != TrendClimatology.RELATION_UNAVAILABLE) {
                return c.getString(R.string.trend_three_hours_typical,
                        sentenceDelta(c, delta), sentenceValue(c, typical),
                        typicalRelationText(c, relation));
            }
        }
        return c.getString(R.string.trend_three_hours_value, sentenceDelta(c, delta));
    }

    private static String typicalRelationText(Context c, int relation) {
        switch (relation) {
            case TrendClimatology.RELATION_WEAKER:
                return c.getString(R.string.trend_relation_weaker);
            case TrendClimatology.RELATION_TYPICAL:
                return c.getString(R.string.trend_relation_typical);
            case TrendClimatology.RELATION_STRONGER:
                return c.getString(R.string.trend_relation_stronger);
            case TrendClimatology.RELATION_MUCH_STRONGER:
                return c.getString(R.string.trend_relation_much_stronger);
            default:
                return c.getString(R.string.trend_relation_typical);
        }
    }

    public static String normalExplanation(Context c, TrendSnapshot snapshot) {
        if (snapshot.delta3h != null) {
            return c.getString(R.string.trend_three_hours_value, sentenceDelta(c, snapshot.delta3h));
        }
        if (snapshot.delta1h != null) {
            return c.getString(R.string.trend_hour_value, sentenceDelta(c, snapshot.delta1h));
        }
        return "";
    }

    public static String title(Context c, AlertState state) {
        switch (state) {
            case WATCH_FALL:
                return c.getString(R.string.alert_watch_fall_title);
            case CRITICAL_FALL:
                return c.getString(R.string.alert_critical_fall_title);
            case WATCH_RISE:
                return c.getString(R.string.alert_watch_rise_title);
            case CRITICAL_RISE:
                return c.getString(R.string.alert_critical_rise_title);
            default:
                return c.getString(R.string.status_no_change_title);
        }
    }

    public static String body(Context c, AlertState state, TrendSnapshot snapshot,
                              Sensitivity sensitivity) {
        if (state == AlertState.NONE || snapshot == null) {
            return c.getString(R.string.alert_generic_body);
        }
        WindowDelta wd = bestWindow(snapshot, state, sensitivity);
        if (wd == null) {
            return c.getString(R.string.alert_generic_body);
        }
        String delta = signedDelta(c, wd.delta);
        String window = c.getString(wd.windowHours == 1
                ? R.string.window_hour : R.string.window_three_hours);
        int bodyRes;
        switch (state) {
            case WATCH_FALL:
                bodyRes = R.string.alert_watch_fall_body;
                break;
            case CRITICAL_FALL:
                bodyRes = R.string.alert_critical_fall_body;
                break;
            case WATCH_RISE:
                bodyRes = R.string.alert_watch_rise_body;
                break;
            case CRITICAL_RISE:
                bodyRes = R.string.alert_critical_rise_body;
                break;
            default:
                return c.getString(R.string.alert_generic_body);
        }
        return c.getString(bodyRes, delta, window);
    }

    /**
     * Выбирает окно, которое сильнее всего превышает порог для данного состояния.
     * Для резкой тревоги сравниваем с критическими порогами, для заметной — с watch.
     */
    public static WindowDelta bestWindow(TrendSnapshot snapshot, AlertState state,
                                         Sensitivity sensitivity) {
        int dir = state.direction;
        boolean critical = state.isCritical();
        double bestRatio = 0.0;
        WindowDelta best = null;
        if (snapshot.delta1h != null) {
            double ratio = dir * snapshot.delta1h
                    / (critical ? sensitivity.critical1h : sensitivity.watch1h);
            if (ratio > bestRatio) {
                bestRatio = ratio;
                best = new WindowDelta(snapshot.delta1h, 1);
            }
        }
        if (snapshot.delta3h != null) {
            double ratio = dir * snapshot.delta3h
                    / (critical ? sensitivity.critical3h : sensitivity.watch3h);
            if (ratio > bestRatio) {
                bestRatio = ratio;
                best = new WindowDelta(snapshot.delta3h, 3);
            }
        }
        return best;
    }

    public static final class WindowDelta {
        public final double delta;
        public final int windowHours;

        WindowDelta(double delta, int windowHours) {
            this.delta = delta;
            this.windowHours = windowHours;
        }
    }
}
