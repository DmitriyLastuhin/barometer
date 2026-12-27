package com.noillicedert.davlenie;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;


import com.google.android.material.card.MaterialCardView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Общие визуальные решения. Доступность важнее декоративности. */
public final class Ui {
    private Ui() {
    }

    public static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }

    /** Делает TextView заголовком для TalkBack и визуально, и в тексте узла. */
    public static void markAsAccessibilityHeading(TextView view) {
        view.setAccessibilityHeading(true);
        view.setScreenReaderFocusable(true);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setHeading(true);
            }
        });
    }

    /**
     * Делает текстовый блок активным элементом TalkBack: ripple, область не
     * меньше 48dp, clickable/focusable для тактильного отклика при переходе.
     * Обработчик нажатия намеренно не назначается — собственного действия нет.
     * Заголовки не активируются: они остаются доступными для TalkBack,
     * но не кликабельными — так же, как заголовки в настройках.
     */
    public static void makeActiveText(TextView view) {
        if (view.isAccessibilityHeading()) {
            return;
        }
        TypedValue background = new TypedValue();
        Context context = view.getContext();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground,
                background, true)) {
            view.setBackgroundResource(background.resourceId);
        }
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setMinHeight(dp(context, 48));
        view.setFocusable(true);
        view.setClickable(true);
        view.setScreenReaderFocusable(true);
    }

    /** Единый формат времени для русского интерфейса: 19:45, без AM/PM. */
    public static String formatTime(long timestampMs) {
        return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(timestampMs));
    }

    public static boolean isNight(Context c) {
        int mode = c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    public static RiskPalette riskPalette(Context c, AlertState state) {
        if (Prefs.isLowVision(c)) {
            return new RiskPalette(Color.BLACK, Color.WHITE, Color.WHITE, Color.WHITE);
        }
        if (isNight(c)) {
            if (state.isCritical()) {
                return new RiskPalette(Color.parseColor("#451712"),
                        Color.parseColor("#EA7A6F"),
                        Color.parseColor("#FFDAD6"),
                        Color.parseColor("#FFE8E4"));
            }
            if (state.isWatch()) {
                return new RiskPalette(Color.parseColor("#382A07"),
                        Color.parseColor("#D6A644"),
                        Color.parseColor("#FFE0A3"),
                        Color.parseColor("#FFEDC8"));
            }
            return new RiskPalette(Color.parseColor("#11332D"),
                    Color.parseColor("#60B5A4"),
                    Color.parseColor("#C4F4E9"),
                    Color.parseColor("#D8F1EC"));
        }
        if (state.isCritical()) {
            return new RiskPalette(Color.parseColor("#FFE7E2"),
                    Color.parseColor("#C64136"),
                    Color.parseColor("#7F1D1D"),
                    Color.parseColor("#5A1A17"));
        }
        if (state.isWatch()) {
            return new RiskPalette(Color.parseColor("#FFF1D2"),
                    Color.parseColor("#B7791F"),
                    Color.parseColor("#5C3900"),
                    Color.parseColor("#4A2E00"));
        }
        return new RiskPalette(Color.parseColor("#E3F2ED"),
                Color.parseColor("#5B9B8C"),
                Color.parseColor("#073B32"),
                Color.parseColor("#143F36"));
    }

    public static void styleStatusCard(Context c, MaterialCardView card,
                                       TextView title, TextView pressure,
                                       TextView explanation,
                                       AlertState state) {
        RiskPalette p = riskPalette(c, state);
        card.setCardBackgroundColor(p.background);
        card.setStrokeColor(p.border);
        card.setStrokeWidth(dp(c, Prefs.isLowVision(c) ? 2 : 1));
        title.setTextColor(p.title);
        pressure.setTextColor(p.title);
        explanation.setTextColor(p.body);
    }

    public static TextView historyRow(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextAppearance(R.style.TextAppearance_Davlenie_Body);
        tv.setPadding(0, dp(c, 12), 0, dp(c, 12));
        tv.setMinHeight(dp(c, 48));
        tv.setGravity(android.view.Gravity.CENTER_VERTICAL);
        makeActiveText(tv);
        return tv;
    }

    public static final class RiskPalette {
        public final int background;
        public final int border;
        public final int title;
        public final int body;

        RiskPalette(int background, int border, int title, int body) {
            this.background = background;
            this.border = border;
            this.title = title;
            this.body = body;
        }
    }
}
