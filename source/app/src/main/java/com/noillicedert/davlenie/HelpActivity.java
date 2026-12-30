package com.noillicedert.davlenie;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;

/**
 * Справка одним прокручиваемым полотном. В каждом разделе заголовок —
 * отдельный элемент с ролью heading для TalkBack, текст — следующий за ним.
 */
public final class HelpActivity extends BaseActivity {
    private static final int[] TITLE_RES = {
            R.string.help_for_whom_heading,
            R.string.help_what_heading,
            R.string.section_units,
            R.string.section_basis,
            R.string.help_alerts_heading,
            R.string.help_data_heading,
            R.string.section_notifications,
            R.string.section_accessibility,
            R.string.section_reliability,
            R.string.section_updates,
            R.string.section_about
    };

    private static final int[][] BODY_RES = {
            {R.string.help_for_whom_text},
            {R.string.help_what_text},
            {R.string.units_help},
            {R.string.basis_text, R.string.sensitivity_help},
            {R.string.help_alerts_text},
            {R.string.help_data_text},
            {R.string.sound_switch_desc, R.string.watch_switch_desc,
                    R.string.rise_switch_desc, R.string.test_notification_note},
            {R.string.help_accessibility_text, R.string.low_vision_switch_desc,
                    R.string.low_vision_note},
            {R.string.reliability_text},
            {R.string.help_updates_text},
            {R.string.about_text}
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_help);
        // У прокручиваемой справки нет отдельного pane title — иначе TalkBack
        // фокусирует весь контейнер. Заголовки разделов ниже размечены как heading.
        setUpScreen(R.string.help_title, false);

        ((MaterialButton) findViewById(R.id.backButton)).setOnClickListener(v -> finish());
        ((MaterialButton) findViewById(R.id.checkUpdatesButton))
                .setOnClickListener(new UpdateButton(this));
        Ui.markAsAccessibilityHeading(findViewById(R.id.helpTitle));
        ((TextView) findViewById(R.id.versionText))
                .setText(getString(R.string.version, versionName()));

        LinearLayout sections = findViewById(R.id.helpSections);
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < TITLE_RES.length; i++) {
            TextView heading = new TextView(this);
            heading.setText(TITLE_RES[i]);
            heading.setTextAppearance(R.style.TextAppearance_Davlenie_Body);
            heading.setTypeface(Typeface.DEFAULT_BOLD);
            Ui.markAsAccessibilityHeading(heading);
            heading.setPadding(0, i == 0 ? 0 : Math.round(16 * density), 0, 0);
            sections.addView(heading, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));

            TextView body = new TextView(this);
            body.setText(buildBody(i));
            body.setTextAppearance(R.style.TextAppearance_Davlenie_Body);
            sections.addView(body, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        // Все текстовые блоки справки: сначала ссылки, затем активный элемент
        // TalkBack без собственного действия. Заголовки сохраняют роль heading.
        linkifyNonHeadingText(findViewById(R.id.contentRoot));
    }

    private void linkifyNonHeadingText(View view) {
        if (view instanceof MaterialButton) {
            return;
        }
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            if (!text.isAccessibilityHeading()) {
                Links.makeClickable(text);
                // Активный элемент нужен для тактильного отклика TalkBack.
                // Обработчик нажатия не назначаем: у текста справки нет действия.
                Ui.makeActiveText(text);
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                linkifyNonHeadingText(group.getChildAt(i));
            }
        }
    }

    private CharSequence buildBody(int index) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < BODY_RES[index].length; i++) {
            if (i > 0) {
                text.append("\n\n");
            }
            text.append(getString(BODY_RES[index][i]));
        }
        return text;
    }

    private String versionName() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionName == null ? "неизвестна" : info.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "неизвестна";
        }
    }

}
