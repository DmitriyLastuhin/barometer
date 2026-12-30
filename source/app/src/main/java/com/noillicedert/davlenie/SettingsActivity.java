package com.noillicedert.davlenie;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.button.MaterialButton;

import java.util.TimeZone;

/** Настройки звука, порогов, доступности и локальных данных. */
public final class SettingsActivity extends BaseActivity {
    private static final int REQUEST_TEST_NOTIFICATIONS = 1002;
    private static final int REQUEST_ALTITUDE_NORM = 1003;

    private SwitchCompat soundSwitch;
    private SwitchCompat watchSwitch;
    private SwitchCompat riseSwitch;
    private SwitchCompat altitudeNormSwitch;
    private SwitchCompat quietHoursSwitch;
    private View quietHoursControls;
    private MaterialButton quietStartButton;
    private MaterialButton quietEndButton;
    private RadioGroup sensitivityGroup;
    private RadioGroup unitGroup;
    private RadioGroup historyRetentionGroup;
    private boolean pendingTestAfterPermission;
    private boolean pendingAltitudeAfterPermission;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        // Pane title делал прокручиваемый контейнер отдельным пунктом TalkBack:
        // фокус охватывал весь экран настроек и разделы с заголовками не читались.
        // Заголовок «Настройки» уже есть на экране как отдельный heading.
        setUpScreen(R.string.settings_pane_title, false);

        ((MaterialButton) findViewById(R.id.backButton)).setOnClickListener(v -> finish());
        bindSwitches();
        bindQuietHours();
        bindHistoryRetention();
        bindUnits();
        bindSensitivity();
        bindSectionHeadings();
        updateSensitivityLabels();

        ((MaterialButton) findViewById(R.id.testNotificationButton))
                .setOnClickListener(v -> onTestClicked());
        ((MaterialButton) findViewById(R.id.notificationSystemButton))
                .setOnClickListener(v -> openNotificationSettings());
        ((MaterialButton) findViewById(R.id.clearHistoryButton))
                .setOnClickListener(v -> confirmClearHistory());
        ((MaterialButton) findViewById(R.id.openAppSettingsButton))
                .setOnClickListener(v -> openAppDetails());
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Пользователь мог выдать точное местоположение в системных
        // настройках и вернуться сюда — не заставляем его переключать снова.
        if (pendingAltitudeAfterPermission
                && AltitudeLocator.hasPreciseLocationPermission(this)) {
            enableAltitudeNorm();
        }
    }

    private void bindSectionHeadings() {
        int[] ids = {
                R.id.settingsTitle,
                R.id.notificationsHeading,
                R.id.sensitivityHeading,
                R.id.accessibilityHeading,
                R.id.dataHeading,
                R.id.historyRetentionHeading
        };
        for (int id : ids) {
            Ui.markAsAccessibilityHeading(findViewById(id));
        }
    }

    private void bindSwitches() {
        soundSwitch = findViewById(R.id.soundSwitch);
        soundSwitch.setChecked(Prefs.isSoundEnabled(this));
        soundSwitch.setOnCheckedChangeListener((buttonView, isChecked) ->
                Prefs.setSoundEnabled(this, isChecked));

        watchSwitch = findViewById(R.id.watchSwitch);
        watchSwitch.setChecked(Prefs.isWatchEnabled(this));
        watchSwitch.setOnCheckedChangeListener((buttonView, isChecked) ->
                Prefs.setWatchEnabled(this, isChecked));

        riseSwitch = findViewById(R.id.riseSwitch);
        riseSwitch.setChecked(Prefs.isRiseEnabled(this));
        riseSwitch.setOnCheckedChangeListener((buttonView, isChecked) ->
                Prefs.setRiseEnabled(this, isChecked));

        altitudeNormSwitch = findViewById(R.id.altitudeNormSwitch);
        altitudeNormSwitch.setChecked(Prefs.isAltitudeNormEnabled(this));
        altitudeNormSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked == Prefs.isAltitudeNormEnabled(this)) {
                return;
            }
            if (!isChecked) {
                Prefs.setAltitudeNormEnabled(this, false);
                Prefs.clearAltitude(this);
                AltitudeLocator.cancel();
                return;
            }
            if (AltitudeLocator.hasPreciseLocationPermission(this)) {
                enableAltitudeNorm();
            } else {
                pendingAltitudeAfterPermission = true;
                // До выдачи разрешения переключатель остаётся выключенным.
                buttonView.setChecked(false);
                showAltitudePermissionRationale();
            }
        });
    }

    private void showAltitudePermissionRationale() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.altitude_permission_rationale_title)
                .setMessage(R.string.altitude_permission_rationale_message)
                .setPositiveButton(R.string.altitude_permission_allow, (d, which) ->
                        requestPermissions(new String[]{
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                        }, REQUEST_ALTITUDE_NORM))
                .setNegativeButton(R.string.onboarding_later, (d, which) ->
                        pendingAltitudeAfterPermission = false)
                .show();
    }

    private void enableAltitudeNorm() {
        pendingAltitudeAfterPermission = false;
        Prefs.setAltitudeNormEnabled(this, true);
        if (!altitudeNormSwitch.isChecked()) {
            altitudeNormSwitch.setChecked(true);
        }
        AltitudeLocator.refreshIfNeeded(this);
        Toast.makeText(this, R.string.altitude_norm_locating, Toast.LENGTH_SHORT).show();
    }

    private void bindQuietHours() {
        quietHoursSwitch = findViewById(R.id.quietHoursSwitch);
        quietHoursControls = findViewById(R.id.quietHoursControls);
        quietStartButton = findViewById(R.id.quietStartButton);
        quietEndButton = findViewById(R.id.quietEndButton);
        Ui.makeActiveText((TextView) findViewById(R.id.quietHoursNote));
        quietHoursSwitch.setChecked(Prefs.isQuietHoursEnabled(this));
        updateQuietHoursControls();
        quietHoursSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Prefs.setQuietHoursEnabled(this, isChecked);
            updateQuietHoursControls();
        });
        quietStartButton.setOnClickListener(v -> pickQuietHour(true));
        quietEndButton.setOnClickListener(v -> pickQuietHour(false));
    }

    private void updateQuietHoursControls() {
        boolean enabled = Prefs.isQuietHoursEnabled(this);
        quietHoursControls.setVisibility(enabled ? View.VISIBLE : View.GONE);
        quietStartButton.setText(getString(R.string.quiet_hours_start_button,
                QuietHours.formatHour(Prefs.getQuietHoursStartHour(this))));
        quietEndButton.setText(getString(R.string.quiet_hours_end_button,
                QuietHours.formatHour(Prefs.getQuietHoursEndHour(this))));
    }

    private void pickQuietHour(boolean start) {
        String[] choices = new String[24];
        for (int hour = 0; hour < choices.length; hour++) {
            choices[hour] = QuietHours.formatHour(hour);
        }
        int selected = start ? Prefs.getQuietHoursStartHour(this)
                : Prefs.getQuietHoursEndHour(this);
        new AlertDialog.Builder(this)
                .setTitle(start ? R.string.quiet_hours_pick_start_title
                        : R.string.quiet_hours_pick_end_title)
                .setSingleChoiceItems(choices, selected, (dialog, which) -> {
                    int other = start ? Prefs.getQuietHoursEndHour(this)
                            : Prefs.getQuietHoursStartHour(this);
                    if (which == other) {
                        Toast.makeText(this, R.string.quiet_hours_same_toast,
                                Toast.LENGTH_LONG).show();
                    } else if (start) {
                        Prefs.setQuietHoursStartHour(this, which);
                    } else {
                        Prefs.setQuietHoursEndHour(this, which);
                    }
                    updateQuietHoursControls();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void bindHistoryRetention() {
        historyRetentionGroup = findViewById(R.id.historyRetentionGroup);
        HistoryRetention current = Prefs.getHistoryRetention(this);
        historyRetentionGroup.check(retentionId(current));
        historyRetentionGroup.setOnCheckedChangeListener((group, checkedId) -> {
            HistoryRetention selected = retentionFromId(checkedId);
            if (selected == null) {
                return;
            }
            HistoryRetention stored = Prefs.getHistoryRetention(this);
            if (selected == stored) {
                return;
            }
            if (selected.days < stored.days) {
                AlertDialog dialog = new AlertDialog.Builder(this)
                        .setTitle(R.string.history_retention_shorten_title)
                        .setMessage(getString(R.string.history_retention_shorten_message,
                                selected.days))
                        .setPositiveButton(R.string.history_retention_shorten_confirm,
                                (d, which) -> applyHistoryRetention(selected))
                        .setNegativeButton(R.string.cancel, null)
                        .create();
                dialog.setOnDismissListener(d -> {
                    HistoryRetention nowStored = Prefs.getHistoryRetention(this);
                    if (historyRetentionGroup.getCheckedRadioButtonId()
                            != retentionId(nowStored)) {
                        historyRetentionGroup.check(retentionId(nowStored));
                    }
                });
                dialog.show();
            } else {
                applyHistoryRetention(selected);
            }
        });
    }

    private void applyHistoryRetention(HistoryRetention selected) {
        PressureEngine.get(this).setHistoryRetention(selected);
        Toast.makeText(this, getString(R.string.history_retention_changed, selected.days),
                Toast.LENGTH_SHORT).show();
    }

    private static int retentionId(HistoryRetention value) {
        switch (value) {
            case DAYS_30:
                return R.id.historyRetention30;
            case DAYS_90:
                return R.id.historyRetention90;
            case DAYS_7:
            default:
                return R.id.historyRetention7;
        }
    }

    private static HistoryRetention retentionFromId(int id) {
        if (id == R.id.historyRetention30) {
            return HistoryRetention.DAYS_30;
        }
        if (id == R.id.historyRetention90) {
            return HistoryRetention.DAYS_90;
        }
        if (id == R.id.historyRetention7) {
            return HistoryRetention.DAYS_7;
        }
        return null;
    }

    private void bindSensitivity() {
        sensitivityGroup = findViewById(R.id.sensitivityGroup);
        Sensitivity current = Prefs.getSensitivity(this);
        int checkedId;
        switch (current) {
            case HIGH:
                checkedId = R.id.sensitivityHigh;
                break;
            case STRONG:
                checkedId = R.id.sensitivityStrong;
                break;
            case STANDARD:
            default:
                checkedId = R.id.sensitivityStandard;
                break;
        }
        sensitivityGroup.check(checkedId);
        sensitivityGroup.setOnCheckedChangeListener((group, id) -> {
            if (id == R.id.sensitivityHigh) {
                Prefs.setSensitivity(this, Sensitivity.HIGH);
            } else if (id == R.id.sensitivityStrong) {
                Prefs.setSensitivity(this, Sensitivity.STRONG);
            } else if (id == R.id.sensitivityStandard) {
                Prefs.setSensitivity(this, Sensitivity.STANDARD);
            }
        });
    }

    private void bindUnits() {
        unitGroup = findViewById(R.id.unitGroup);
        PressureUnit current = Prefs.getPressureUnit(this);
        unitGroup.check(current == PressureUnit.HPA ? R.id.unitHpa : R.id.unitMmHg);
        unitGroup.setOnCheckedChangeListener((group, checkedId) -> {
            PressureUnit selected;
            if (checkedId == R.id.unitHpa) {
                selected = PressureUnit.HPA;
            } else if (checkedId == R.id.unitMmHg) {
                selected = PressureUnit.MMHG;
            } else {
                return;
            }
            if (selected == Prefs.getPressureUnit(this)) {
                return;
            }
            Prefs.setPressureUnit(this, selected);
            updateSensitivityLabels();
            PressureEngine.get(this).refreshAlertTextForCurrentUnits();
            PressureMonitorService.refreshMonitorNotification(this);
        });
    }

    /** Подписи порогов показываются в той же единице, что выбрана для всего приложения. */
    private void updateSensitivityLabels() {
        ((RadioButton) findViewById(R.id.sensitivityHigh)).setText(getString(
                R.string.sensitivity_high,
                AlertTexts.valueWithUnit(this, Sensitivity.HIGH.critical3h),
                AlertTexts.valueWithUnit(this, Sensitivity.HIGH.critical1h)));
        ((RadioButton) findViewById(R.id.sensitivityStandard)).setText(getString(
                R.string.sensitivity_standard,
                AlertTexts.valueWithUnit(this, Sensitivity.STANDARD.critical3h),
                AlertTexts.valueWithUnit(this, Sensitivity.STANDARD.critical1h)));
        ((RadioButton) findViewById(R.id.sensitivityStrong)).setText(getString(
                R.string.sensitivity_strong,
                AlertTexts.valueWithUnit(this, Sensitivity.STRONG.critical3h),
                AlertTexts.valueWithUnit(this, Sensitivity.STRONG.critical1h)));
    }

    private void onTestClicked() {
        if (MonitorController.hasNotificationPermission(this)) {
            showTest();
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingTestAfterPermission = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_TEST_NOTIFICATIONS);
        } else {
            showDeniedDialog();
        }
    }

    private void showTest() {
        boolean quietNow = QuietHours.isActive(System.currentTimeMillis(),
                Prefs.isQuietHoursEnabled(this),
                Prefs.getQuietHoursStartHour(this), Prefs.getQuietHoursEndHour(this),
                TimeZone.getDefault());
        NotificationHelper.showTest(this, Prefs.isSoundEnabled(this) && !quietNow);
    }

    private void showDeniedDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.notifications_denied_title)
                .setMessage(R.string.notifications_denied_message)
                .setPositiveButton(R.string.open_settings, (dialog, which) ->
                        openNotificationSettings())
                .setNegativeButton(R.string.close, null)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_ALTITUDE_NORM) {
            if (AltitudeLocator.hasPreciseLocationPermission(this)) {
                if (pendingAltitudeAfterPermission) {
                    enableAltitudeNorm();
                }
            } else {
                pendingAltitudeAfterPermission = false;
                showAltitudePermissionDeniedDialog();
            }
            return;
        }
        if (requestCode != REQUEST_TEST_NOTIFICATIONS) {
            return;
        }
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            if (pendingTestAfterPermission) {
                pendingTestAfterPermission = false;
                showTest();
            }
        } else {
            pendingTestAfterPermission = false;
            showDeniedDialog();
        }
    }

    private void showAltitudePermissionDeniedDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.altitude_permission_denied_title)
                .setMessage(R.string.altitude_permission_denied_message)
                .setPositiveButton(R.string.open_settings, (dialog, which) ->
                        openAppDetails())
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void openNotificationSettings() {
        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void openAppDetails() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())));
    }

    private void confirmClearHistory() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_history_title)
                .setMessage(R.string.clear_history_message)
                .setPositiveButton(R.string.clear, (dialog, which) -> {
                    PressureEngine.get(this).clearHistory();
                    Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
