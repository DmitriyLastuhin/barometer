package com.noillicedert.davlenie;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * Общая основа экранов: системная тема, крупный шрифт для слабовидящих,
 * отступы под системные панели Android 15+ и правильный цвет значков.
 */
public abstract class BaseActivity extends AppCompatActivity {
    private boolean appliedLowVision;

    @Override
    protected void attachBaseContext(Context newBase) {
        boolean lowVision = newBase.getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
                .getBoolean("low_vision", false);
        if (lowVision) {
            Configuration cfg = new Configuration(newBase.getResources().getConfiguration());
            cfg.fontScale = Math.max(cfg.fontScale, 1.32f);
            super.attachBaseContext(newBase.createConfigurationContext(cfg));
        } else {
            super.attachBaseContext(newBase);
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        boolean lowVision = Prefs.isLowVision(this);
        setTheme(lowVision ? R.style.Theme_Davlenie_HighContrast : R.style.Theme_Davlenie);
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        appliedLowVision = lowVision;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (appliedLowVision != Prefs.isLowVision(this)) {
            recreate();
        }
    }

    /**
     * Вызывается после setContentView. Корневой ScrollView получает отступы
     * системных панелей, а содержимое — уникальный pane title для TalkBack.
     */
    protected void setUpScreen(int paneTitleRes) {
        setUpScreen(paneTitleRes, true);
    }

    protected void setUpScreen(int paneTitleRes, boolean setPaneTitle) {
        final View root = findViewById(R.id.root);
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                        | WindowInsetsCompat.Type.displayCutout());
                v.setPadding(0, bars.top, 0, bars.bottom);
                return insets;
            });
            ViewCompat.requestApplyInsets(root);
        }
        View content = findViewById(R.id.contentRoot);
        if (content != null && setPaneTitle) {
            ViewCompat.setAccessibilityPaneTitle(content, getString(paneTitleRes));
        }
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        boolean darkBars = Prefs.isLowVision(this) || Ui.isNight(this);
        controller.setAppearanceLightStatusBars(!darkBars);
        controller.setAppearanceLightNavigationBars(!darkBars);
    }
}
