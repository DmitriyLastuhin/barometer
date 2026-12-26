package com.noillicedert.davlenie;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

/** Главный экран: текущее давление, тенденция и управление наблюдением. */
public final class MainActivity extends BaseActivity implements SensorEventListener {
    private static final int REQUEST_NOTIFICATIONS = 1001;
    private static final int REQUEST_LOCATION_NORM = 1004;
    private static final long SENSOR_PERIOD_US = 5_000_000L;
    private static final long STALE_AFTER_MS = 2L * 60L * 1000L;
    private static final long UI_TICK_MS = 5_000L;
    // После запуска и возврата с другого экрана слушатель датчика только что
    // зарегистрирован. Даём ему время ответить, прежде чем называть показания
    // устаревшими: обычный первый отклик приходит примерно за секунду.
    private static final long SENSOR_RESPONSE_GRACE_MS = 8_000L;
    // TalkBack успевает назначить свой начальный фокус после onWindowFocusChanged;
    // через 800 мс переводим его на карточку давления.
    private static final long PRESSURE_FOCUS_DELAY_MS = 800L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refreshUi();
            handler.postDelayed(this, UI_TICK_MS);
        }
    };

    private PressureEngine engine;
    private SensorManager sensorManager;
    private Sensor pressureSensor;
    private boolean hasSensor;
    private boolean sensorRegistered;
    private boolean pendingEnableAfterPermission;
    private boolean notificationPermissionRequestInFlight;
    private boolean altitudePermissionPromptShowing;
    private AlertState lastCardState;
    private boolean pendingPressureFocus;

    private View mainContent;
    private View topBar;
    private View bottomBar;
    private View sensorMissing;
    private MaterialCardView statusCard;
    private TextView statusTitle;
    private TextView pressureValue;
    private TextView updatedAt;
    private TextView statusExplanation;
    private TextView altitudeNormText;
    private TextView trendOneHour;
    private TextView trendThreeHours;
    private MaterialButton monitorButton;
    private MaterialButton historyButton;
    private MaterialButton settingsButton;
    private MaterialButton helpButton;
    private TextView notificationWarning;
    private MaterialButton openNotificationSettingsButton;

    private final Runnable pressureFocus = new Runnable() {
        @Override
        public void run() {
            if (!pendingPressureFocus) {
                return;
            }
            AccessibilityManager am = (AccessibilityManager)
                    getSystemService(ACCESSIBILITY_SERVICE);
            if (!hasSensor || statusCard == null || am == null || !am.isEnabled()) {
                pendingPressureFocus = false;
                return;
            }
            if (!statusCard.isShown() || !statusCard.hasWindowFocus()) {
                // Окно ещё не получило фокус. Не сдаёмся: onWindowFocusChanged
                // запустит эту же попытку, когда экран действительно готов.
                return;
            }
            pendingPressureFocus = false;
            statusCard.performAccessibilityAction(
                    AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        setUpScreen(R.string.main_pane_title);

        engine = PressureEngine.get(this);
        bindViews();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+ умеет запросить начальный accessibility-фокус для
            // конкретного узла. Тогда TalkBack сразу открывает карточку
            // давления и не фокусирует сначала кнопку «О приложении».
            statusCard.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View host,
                                                              AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setRequestInitialAccessibilityFocus(true);
                }
            });
        }
        if (Prefs.isLowVision(this)) {
            // В этом режиме шрифт уже увеличен на 32%; чуть уменьшаем только
            // самое крупное число, чтобы «760,0 мм рт. ст.» или «1025,5 гПа»
            // оставалось одной строкой.
            pressureValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f);
        }

        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        pressureSensor = sensorManager == null ? null
                : sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE);
        hasSensor = pressureSensor != null;

        monitorButton.setOnClickListener(v -> onMonitorButton());
        openNotificationSettingsButton.setOnClickListener(v -> openNotificationSettings());
        historyButton.setOnClickListener(v ->
                startActivity(new Intent(this, HistoryActivity.class)));
        settingsButton.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        helpButton.setOnClickListener(v ->
                startActivity(new Intent(this, HelpActivity.class)));

        if (!hasSensor) {
            mainContent.setVisibility(View.GONE);
            topBar.setVisibility(View.GONE);
            bottomBar.setVisibility(View.GONE);
            sensorMissing.setVisibility(View.VISIBLE);
        } else if (!Prefs.sawOnboarding(this)) {
            showOnboarding();
        }
    }

    private void bindViews() {
        mainContent = findViewById(R.id.mainContent);
        topBar = findViewById(R.id.topBar);
        bottomBar = findViewById(R.id.bottomBar);
        sensorMissing = findViewById(R.id.sensorMissing);
        statusCard = findViewById(R.id.statusCard);
        statusTitle = findViewById(R.id.statusTitle);
        pressureValue = findViewById(R.id.pressureValue);
        updatedAt = findViewById(R.id.updatedAt);
        statusExplanation = findViewById(R.id.statusExplanation);
        altitudeNormText = findViewById(R.id.altitudeNormText);
        trendOneHour = findViewById(R.id.trendOneHour);
        trendThreeHours = findViewById(R.id.trendThreeHours);
        monitorButton = findViewById(R.id.monitorButton);
        historyButton = findViewById(R.id.historyButton);
        settingsButton = findViewById(R.id.settingsButton);
        helpButton = findViewById(R.id.helpButton);
        notificationWarning = findViewById(R.id.notificationWarning);
        openNotificationSettingsButton = findViewById(R.id.openNotificationSettingsButton);
    }

    @Override
    protected void onResume() {
        super.onResume();
        notificationPermissionRequestInFlight = false;
        if (hasSensor) {
            // Если службу остановила система, возвращаем её без действий пользователя.
            if (Prefs.isMonitoringEnabled(this)) {
                MonitorController.start(this);
            }
            if (!sensorRegistered) {
                sensorRegistered = sensorManager.registerListener(this, pressureSensor,
                        (int) SENSOR_PERIOD_US, 0, handler);
            }
            AltitudeLocator.refreshIfNeeded(this);
            if (pendingEnableAfterPermission
                    && MonitorController.hasNotificationPermission(this)) {
                pendingEnableAfterPermission = false;
                startMonitoringNow();
            }
        }
        handler.removeCallbacks(ticker);
        // Первое обновление — после отклика датчика (onSensorChanged) или по
        // истечении короткой паузы. Иначе при возврате с другого экрана мы
        // успеваем показать «Датчик не отвечает» по старому фоновому отсчёту.
        handler.postDelayed(ticker, SENSOR_RESPONSE_GRACE_MS);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Запасной путь для Android 10–13, где запроса начального
            // accessibility-фокуса ещё нет.
            pendingPressureFocus = true;
            handler.removeCallbacks(pressureFocus);
            handler.postDelayed(pressureFocus, PRESSURE_FOCUS_DELAY_MS);
        }
        if (Prefs.sawOnboarding(this)) {
            maybeAskAltitudeNormPermission();
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        pendingPressureFocus = false;
        handler.removeCallbacks(pressureFocus);
        if (sensorRegistered && sensorManager != null) {
            sensorManager.unregisterListener(this);
            sensorRegistered = false;
        }
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && pendingPressureFocus) {
            handler.removeCallbacks(pressureFocus);
            handler.postDelayed(pressureFocus, PRESSURE_FOCUS_DELAY_MS);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(ticker);
        super.onDestroy();
    }

    private void onMonitorButton() {
        if (Prefs.isMonitoringEnabled(this)) {
            MonitorController.stop(this);
            refreshUi();
            return;
        }
        tryEnableMonitoring();
    }

    private void tryEnableMonitoring() {
        if (!hasSensor) {
            return;
        }
        if (MonitorController.hasNotificationPermission(this)) {
            startMonitoringNow();
            return;
        }
        pendingEnableAfterPermission = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionRequestInFlight = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATIONS);
        } else {
            showNotificationsDeniedDialog();
        }
    }

    private void startMonitoringNow() {
        boolean ok = MonitorController.start(this);
        if (!ok) {
            Toast.makeText(this, R.string.monitoring_start_failed, Toast.LENGTH_LONG).show();
        }
        refreshUi();
    }

    private void showOnboarding() {
        final boolean alreadyAllowed = MonitorController.hasNotificationPermission(this);
        new AlertDialog.Builder(this)
                .setTitle(R.string.onboarding_title)
                .setMessage(R.string.onboarding_message)
                .setCancelable(false)
                .setPositiveButton(alreadyAllowed
                                ? R.string.onboarding_enable : R.string.onboarding_allow,
                        (dialog, which) -> {
                            Prefs.setSawOnboarding(this, true);
                            if (alreadyAllowed) {
                                startMonitoringNow();
                            } else {
                                pendingEnableAfterPermission = true;
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionRequestInFlight = true;
                                    requestPermissions(
                                            new String[]{Manifest.permission.POST_NOTIFICATIONS},
                                            REQUEST_NOTIFICATIONS);
                                } else {
                                    showNotificationsDeniedDialog();
                                }
                            }
                        })
                .setNegativeButton(R.string.onboarding_later, (dialog, which) ->
                        Prefs.setSawOnboarding(this, true))
                .setOnDismissListener(dialog -> {
                    if (Prefs.sawOnboarding(this)) {
                        maybeAskAltitudeNormPermission();
                    }
                })
                .show();
    }

    /**
     * Коротко объясняет, зачем нужно точное местоположение, и только после
     * согласия показывает системный запрос. Повторно не настаивает.
     */
    private void maybeAskAltitudeNormPermission() {
        if (!hasSensor || altitudePermissionPromptShowing) {
            return;
        }
        if (!Prefs.sawOnboarding(this) || !Prefs.isAltitudeNormEnabled(this)) {
            return;
        }
        if (AltitudeLocator.hasPreciseLocationPermission(this)
                || Prefs.hasAskedAltitudePermission(this)
                || notificationPermissionRequestInFlight) {
            return;
        }
        Prefs.setAskedAltitudePermission(this, true);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.altitude_permission_rationale_title)
                .setMessage(R.string.altitude_permission_rationale_message)
                .setCancelable(false)
                .setPositiveButton(R.string.altitude_permission_allow,
                        (d, which) -> requestAltitudeNormPermission())
                .setNegativeButton(R.string.onboarding_later, (d, which) -> {
                    Prefs.setAltitudeNormEnabled(this, false);
                    Prefs.clearAltitude(this);
                    AltitudeLocator.cancel();
                    refreshUi();
                })
                .create();
        dialog.setOnDismissListener(d -> altitudePermissionPromptShowing = false);
        altitudePermissionPromptShowing = true;
        dialog.show();
    }

    private void requestAltitudeNormPermission() {
        requestPermissions(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
        }, REQUEST_LOCATION_NORM);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_LOCATION_NORM) {
            if (AltitudeLocator.hasPreciseLocationPermission(this)) {
                AltitudeLocator.refreshIfNeeded(this);
            } else {
                Prefs.setAltitudeNormEnabled(this, false);
                Prefs.clearAltitude(this);
                AltitudeLocator.cancel();
                showAltitudeNormPermissionDeniedDialog();
            }
            refreshUi();
            return;
        }
        if (requestCode != REQUEST_NOTIFICATIONS) {
            return;
        }
        notificationPermissionRequestInFlight = false;
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            if (pendingEnableAfterPermission) {
                pendingEnableAfterPermission = false;
                startMonitoringNow();
            }
            maybeAskAltitudeNormPermission();
        } else {
            pendingEnableAfterPermission = true;
            showNotificationsDeniedDialog();
        }
        refreshUi();
    }

    private void showNotificationsDeniedDialog() {
        AlertDialog deniedDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.notifications_denied_title)
                .setMessage(R.string.notifications_denied_message)
                .setPositiveButton(R.string.open_settings, (d, which) ->
                        openNotificationSettings())
                .setNegativeButton(R.string.close, null)
                .create();
        deniedDialog.setOnDismissListener(d -> maybeAskAltitudeNormPermission());
        deniedDialog.show();
    }

    private void showAltitudeNormPermissionDeniedDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.altitude_permission_denied_title)
                .setMessage(R.string.altitude_permission_denied_message)
                .setPositiveButton(R.string.open_settings, (dialog, which) ->
                        openAppDetails())
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void openAppDetails() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())));
    }

    private void openNotificationSettings() {
        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        startActivity(i);
    }

    private void refreshUi() {
        if (!hasSensor || engine == null) {
            return;
        }
        long now = System.currentTimeMillis();
        TrendSnapshot snapshot = engine.getSnapshot(now);
        AlertState displayState = engine.getDisplayState(now, true);
        AlertState cardState = displayState;

        String title;
        String explanation;
        String updated;
        String pressureText;
        String pressureDescription;

        boolean stale = snapshot.hasReading()
                && snapshot.latestAgeMs(now) > STALE_AFTER_MS;
        AltitudeStatus altitude = assessAltitude(snapshot);
        String altitudeLine = altitude == null
                ? "" : altitude.alertDetail;
        if (!snapshot.hasReading()) {
            title = getString(R.string.status_waiting_title);
            explanation = getString(R.string.status_waiting_explanation);
            updated = getString(R.string.status_update_never);
            pressureText = getString(R.string.status_waiting_value);
            pressureDescription = getString(R.string.pressure_description_waiting);
            cardState = AlertState.NONE;
        } else {
            pressureText = AlertTexts.valueWithUnit(this, snapshot.latestHpa);
            PressureUnit unit = Prefs.getPressureUnit(this);
            pressureDescription = getString(R.string.pressure_description,
                    AlertTexts.formatNumber(this, unit.fromHpa(snapshot.latestHpa)),
                    getString(unit.spokenLabelRes));
            String time = Ui.formatTime(snapshot.latestTimestampMs);
            if (stale) {
                title = getString(R.string.status_stale_title);
                explanation = getString(R.string.status_stale_explanation);
                updated = getString(R.string.updated_long_ago, time);
                cardState = AlertState.NONE;
            } else {
                updated = getString(R.string.updated_at, time);
                if (displayState != AlertState.NONE) {
                    title = AlertTexts.title(this, displayState);
                    if (snapshot.hasAnyTrend()) {
                        // Пересчитываем из свежих данных и текущих единиц, чтобы
                        // карточка не показывала старую единицу после переключения.
                        explanation = AlertTexts.body(this, displayState, snapshot,
                                Prefs.getSensitivity(this));
                    } else {
                        String stored = Prefs.getAlertBody(this);
                        explanation = stored.isEmpty()
                                ? AlertTexts.body(this, displayState, snapshot,
                                Prefs.getSensitivity(this))
                                : stored;
                    }
                } else if (altitude != null && altitude.title != null) {
                    // Один главный вывод на карточке. Отдельного
                    // «Существенных изменений нет» рядом с нормой высоты нет.
                    title = altitude.title;
                    explanation = "";
                    altitudeLine = altitude.detail;
                } else if (!snapshot.hasAnyTrend()) {
                    title = getString(R.string.status_accumulating_title);
                    explanation = getString(R.string.status_accumulating_explanation);
                } else {
                    title = getString(R.string.status_no_change_title);
                    // Нормальное состояние уже полностью описано в группе
                    // текущих данных; отдельная длинная строка не нужна.
                    explanation = "";
                }
            }
        }
        if (stale || altitude == null) {
            altitudeLine = "";
        }
        double displayedHpa = snapshot.hasReading() ? snapshot.latestHpa : Double.NaN;
        boolean seaLevel = snapshot.hasReading() && !stale
                && altitude != null && !Double.isNaN(altitude.seaLevelHpa);
        if (seaLevel) {
            displayedHpa = altitude.seaLevelHpa;
            pressureText = AlertTexts.valueWithUnit(this, displayedHpa);
            PressureUnit unit = Prefs.getPressureUnit(this);
            pressureDescription = getString(R.string.pressure_description_sea_level,
                    AlertTexts.formatNumber(this, unit.fromHpa(displayedHpa)),
                    getString(unit.spokenLabelRes));
        }

        setTextIfChanged(statusTitle, title);
        setTextIfChanged(pressureValue, pressureText);
        if (!TextUtils.equals(pressureValue.getContentDescription(), pressureDescription)) {
            pressureValue.setContentDescription(pressureDescription);
        }
        setTextIfChanged(updatedAt, updated);
        setTextIfChanged(altitudeNormText, altitudeLine);
        setVisibilityIfChanged(altitudeNormText,
                altitudeLine.isEmpty() ? View.GONE : View.VISIBLE);
        setTextIfChanged(statusExplanation, explanation);
        setVisibilityIfChanged(statusExplanation, explanation.isEmpty() ? View.GONE : View.VISIBLE);
        // Не трогаем оформление и не шлём accessibility-события каждые 5 секунд,
        // если состояние не изменилось: TalkBack не должен просыпаться впустую.
        if (lastCardState != cardState) {
            Ui.styleStatusCard(this, statusCard, statusTitle, pressureValue, updatedAt,
                    statusExplanation, cardState);
            Ui.RiskPalette palette = Ui.riskPalette(this, cardState);
            trendOneHour.setTextColor(palette.body);
            trendThreeHours.setTextColor(palette.body);
            lastCardState = cardState;
        }

        setTextIfChanged(trendOneHour, AlertTexts.mainTrendHour(this, snapshot.delta1h));
        setTextIfChanged(trendThreeHours, AlertTexts.mainTrendThreeHours(this, snapshot.delta3h));

        // TalkBack читает всю текущую сводку одним коротким элементом,
        // без поясняющих абзацев. Пояснение состояния — отдельная строка ниже.
        String liveDescription = buildLiveDescription(title, updated, snapshot,
                altitudeLine, displayedHpa);
        if (!TextUtils.equals(statusCard.getContentDescription(), liveDescription)) {
            statusCard.setContentDescription(liveDescription);
        }

        boolean monitoringOn = Prefs.isMonitoringEnabled(this);
        setTextIfChanged(monitorButton, getText(monitoringOn
                ? R.string.monitor_button_stop : R.string.monitor_button_start));
        setContentDescriptionIfChanged(monitorButton, getString(monitoringOn
                ? R.string.monitor_button_stop : R.string.monitor_button_start));
        setContentDescriptionIfChanged(historyButton,
                getString(R.string.history_button_description));
        setContentDescriptionIfChanged(settingsButton,
                getString(R.string.settings_button_description));
        setContentDescriptionIfChanged(helpButton,
                getString(R.string.help_button_description));

        boolean notificationsDenied = !MonitorController.hasNotificationPermission(this);
        setVisibilityIfChanged(notificationWarning,
                notificationsDenied ? View.VISIBLE : View.GONE);
        setVisibilityIfChanged(openNotificationSettingsButton,
                notificationsDenied ? View.VISIBLE : View.GONE);
    }

    private String buildLiveDescription(String title, String updated,
                                        TrendSnapshot snapshot, String altitudeLine,
                                        double displayedHpa) {
        if (!snapshot.hasReading()) {
            return getString(R.string.live_waiting_description, title);
        }
        StringBuilder text = new StringBuilder();
        text.append(getString(R.string.live_pressure_prefix,
                AlertTexts.valueSpoken(this, displayedHpa)));
        text.append(' ').append(title);
        if (!title.endsWith(".")) {
            text.append('.');
        }
        if (!altitudeLine.isEmpty()) {
            text.append(' ').append(altitudeLine);
        }
        text.append(' ').append(AlertTexts.mainTrendHour(this, snapshot.delta1h));
        text.append(' ').append(AlertTexts.mainTrendThreeHours(this, snapshot.delta3h));
        text.append(' ').append(updated).append('.');
        return text.toString();
    }

    private AltitudeStatus assessAltitude(TrendSnapshot snapshot) {
        if (!Prefs.isAltitudeNormEnabled(this)) {
            return null;
        }
        if (!AltitudeLocator.hasPreciseLocationPermission(this)) {
            String message = getString(R.string.altitude_norm_permission_needed);
            return new AltitudeStatus(null, message, message, Double.NaN);
        }
        if (!AltitudeLocator.isLocationEnabled(this)) {
            String message = getString(R.string.altitude_norm_location_off);
            return new AltitudeStatus(null, message, message, Double.NaN);
        }
        if (!snapshot.hasReading()) {
            if (AltitudeLocator.isPending()) {
                String message = getString(R.string.altitude_norm_locating);
                return new AltitudeStatus(null, message, message, Double.NaN);
            }
            return null;
        }
        double altitude = Prefs.getAltitudeMeters(this);
        if (Double.isNaN(altitude) || Prefs.getAltitudeTimeMs(this) <= 0L) {
            String message = AltitudeLocator.isPending()
                    ? getString(R.string.altitude_norm_locating)
                    : getString(R.string.altitude_norm_unavailable);
            return new AltitudeStatus(null, message, message, Double.NaN);
        }
        String altitudeText = String.valueOf(Math.round(altitude));
        double seaLevelHpa = AltitudeNorm.seaLevelHpa(snapshot.latestHpa, altitude);
        AltitudeNorm.State state = AltitudeNorm.classifySeaLevel(seaLevelHpa);
        if (state == null) {
            String message = getString(R.string.altitude_norm_unavailable);
            return new AltitudeStatus(null, message, message, Double.NaN);
        }
        String basis = getString(R.string.altitude_basis_line, altitudeText);
        if (state == AltitudeNorm.State.NORMAL) {
            return new AltitudeStatus(
                    getString(R.string.altitude_verdict_in_range),
                    basis,
                    getString(R.string.altitude_relation_in_range, altitudeText),
                    seaLevelHpa);
        }
        String deviation = AlertTexts.sentenceValue(this,
                Math.abs(seaLevelHpa - AltitudeNorm.STANDARD_SEA_LEVEL_HPA));
        int verdictRes = state == AltitudeNorm.State.ABOVE
                ? R.string.altitude_verdict_above : R.string.altitude_verdict_below;
        int relationRes = state == AltitudeNorm.State.ABOVE
                ? R.string.altitude_relation_above : R.string.altitude_relation_below;
        return new AltitudeStatus(
                getString(verdictRes, deviation),
                basis,
                getString(relationRes, altitudeText, deviation),
                seaLevelHpa);
    }

    private static final class AltitudeStatus {
        final String title;
        final String detail;
        final String alertDetail;
        final double seaLevelHpa;

        AltitudeStatus(String title, String detail, String alertDetail, double seaLevelHpa) {
            this.title = title;
            this.detail = detail;
            this.alertDetail = alertDetail;
            this.seaLevelHpa = seaLevelHpa;
        }
    }

    private static void setTextIfChanged(TextView view, CharSequence value) {
        if (!TextUtils.equals(view.getText(), value)) {
            view.setText(value);
        }
    }

    private static void setVisibilityIfChanged(View view, int visibility) {
        if (view.getVisibility() != visibility) {
            view.setVisibility(visibility);
        }
    }

    private static void setContentDescriptionIfChanged(View view, CharSequence value) {
        if (!TextUtils.equals(view.getContentDescription(), value)) {
            view.setContentDescription(value);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.sensor == null
                || event.sensor.getType() != Sensor.TYPE_PRESSURE
                || event.values == null || event.values.length == 0) {
            return;
        }
        float value = event.values[0];
        if (Float.isFinite(value)) {
            engine.acceptReading(value, System.currentTimeMillis());
            // Не ждём следующего тика: отклик датчика сразу обновляет карточку.
            // Это происходит и тогда, когда запись пропущена как слишком частая:
            // сам датчик при этом ответил, и сообщение об отказе не нужно.
            refreshUi();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Достаточно собственного временного ряда; см. PressureMonitorService.
    }
}
