package com.noillicedert.davlenie;

import android.Manifest;
import android.content.Context;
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
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.GravityCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Главный экран: текущее давление, тенденция и управление наблюдением. */
public final class MainActivity extends BaseActivity implements SensorEventListener {
    private static final int REQUEST_NOTIFICATIONS = 1001;
    private static final int REQUEST_LOCATION_NORM = 1004;
    private static final long SENSOR_PERIOD_US = 5_000_000L;
    private static final long UI_TICK_MS = 5_000L;
    private static final long DRAWER_FOCUS_DELAY_MS = 150L;
    private static final long DRAWER_EXIT_FOCUS_DELAY_MS = 300L;
    // После запуска и возврата с другого экрана слушатель датчика только что
    // зарегистрирован. Даём ему время ответить, прежде чем называть показания
    // устаревшими: обычный первый отклик приходит примерно за секунду.
    private static final long SENSOR_RESPONSE_GRACE_MS = 8_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            awaitingSensorResponse = false;
            refreshUi();
            handler.postDelayed(this, UI_TICK_MS);
        }
    };

    private PressureEngine engine;
    private SensorManager sensorManager;
    private Sensor pressureSensor;
    private boolean hasSensor;
    private boolean sensorRegistered;
    private boolean awaitingSensorResponse = true;
    private boolean pendingEnableAfterPermission;
    private boolean notificationPermissionRequestInFlight;
    private boolean altitudePermissionPromptShowing;
    private AlertState lastCardState;
    private final ExecutorService summaryExecutor = Executors.newSingleThreadExecutor();
    private volatile int summaryGeneration;
    /** Прошлое распределение часовых и трёхчасовых изменений, только UI-поток. */
    private TrendClimatology trendClimatology;
    private boolean compactSpacing;
    private int compactSavedContentPx;
    private int compactSavedViewportPx;
    private final ViewTreeObserver.OnGlobalLayoutListener spacingLayoutListener =
            this::adjustSpacingToViewport;

    private ScrollView mainScroll;
    private View rootContent;
    private View contentRoot;
    private View appTitle;
    private View cardContent;
    private View mainContent;
    private View topBar;
    private View sensorMissing;
    private MaterialCardView statusCard;
    private TextView statusTitle;
    private TextView pressureValue;
    private TextView statusExplanation;
    private TextView altitudeNormText;
    private TextView lastUpdated;
    private TextView trendHeading;
    private TextView trendOneHour;
    private TextView trendThreeHours;
    private TextView daySummaryChange;
    private TextView lastChange;
    private MaterialButton monitorButton;
    private DrawerLayout drawerLayout;
    private View menuDrawer;
    private MaterialButton menuButton;
    private MaterialButton menuHistory;
    private MaterialButton menuAlertJournal;
    private MaterialButton menuSettings;
    private MaterialButton menuSensorInfo;
    private MaterialButton menuAbout;
    private SwitchCompat menuLowVision;
    private OnBackPressedCallback drawerBackCallback;
    private boolean drawerItemSelected;
    private View drawerReturnFocus;
    private TextView notificationWarning;
    private MaterialButton openNotificationSettingsButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        setUpScreen(R.string.main_pane_title);

        engine = PressureEngine.get(this);
        bindViews();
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
        menuButton.setOnClickListener(v -> openMenu());
        menuHistory.setOnClickListener(v -> openFromMenu(new Intent(this, HistoryActivity.class)));
        menuAlertJournal.setOnClickListener(v -> openFromMenu(
                new Intent(this, AlertJournalActivity.class)));
        menuSettings.setOnClickListener(v -> openFromMenu(new Intent(this, SettingsActivity.class)));
        menuSensorInfo.setOnClickListener(v -> openFromMenu(new Intent(this, SensorInfoActivity.class)));
        menuAbout.setOnClickListener(v -> openFromMenu(new Intent(this, HelpActivity.class)));
        menuLowVision.setChecked(Prefs.isLowVision(this));
        menuLowVision.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked != Prefs.isLowVision(this)) {
                Prefs.setLowVision(this, isChecked);
                // Пересоздание Activity сохранило бы открытый ящик без фокуса
                // TalkBack. Закрываем его, чтобы новый режим начинался с экрана.
                drawerItemSelected = true;
                drawerLayout.closeDrawer(GravityCompat.START, false);
                recreate();
            }
        });
        setUpDrawer();

        if (!hasSensor) {
            mainContent.setVisibility(View.GONE);
            monitorButton.setVisibility(View.GONE);
            sensorMissing.setVisibility(View.VISIBLE);
        } else if (!Prefs.sawOnboarding(this)) {
            showOnboarding();
        }
    }

    private void bindViews() {
        mainScroll = findViewById(R.id.mainScroll);
        rootContent = findViewById(R.id.root);
        contentRoot = findViewById(R.id.contentRoot);
        appTitle = findViewById(R.id.appTitle);
        cardContent = findViewById(R.id.cardContent);
        mainContent = findViewById(R.id.mainContent);
        topBar = findViewById(R.id.topBar);
        sensorMissing = findViewById(R.id.sensorMissing);
        statusCard = findViewById(R.id.statusCard);
        statusTitle = findViewById(R.id.statusTitle);
        pressureValue = findViewById(R.id.pressureValue);
        statusExplanation = findViewById(R.id.statusExplanation);
        altitudeNormText = findViewById(R.id.altitudeNormText);
        lastUpdated = findViewById(R.id.lastUpdated);
        trendHeading = findViewById(R.id.trendHeading);
        trendOneHour = findViewById(R.id.trendOneHour);
        trendThreeHours = findViewById(R.id.trendThreeHours);
        daySummaryChange = findViewById(R.id.daySummaryChange);
        lastChange = findViewById(R.id.lastChange);
        monitorButton = findViewById(R.id.monitorButton);
        drawerLayout = findViewById(R.id.drawerLayout);
        menuDrawer = findViewById(R.id.menuDrawer);
        menuButton = findViewById(R.id.menuButton);
        menuLowVision = findViewById(R.id.menuLowVision);
        menuHistory = findViewById(R.id.menuHistory);
        menuAlertJournal = findViewById(R.id.menuAlertJournal);
        menuSettings = findViewById(R.id.menuSettings);
        menuSensorInfo = findViewById(R.id.menuSensorInfo);
        menuAbout = findViewById(R.id.menuAbout);
        notificationWarning = findViewById(R.id.notificationWarning);
        openNotificationSettingsButton = findViewById(R.id.openNotificationSettingsButton);
        Ui.markAsAccessibilityHeading(trendHeading);
        ViewCompat.setOnApplyWindowInsetsListener(menuDrawer, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(0, bars.top, 0, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(menuDrawer);
        makeActiveRow(statusTitle);
        makeActiveRow(pressureValue);
        makeActiveRow(altitudeNormText);
        makeActiveRow(lastUpdated);
        makeActiveRow(trendOneHour);
        makeActiveRow(trendThreeHours);
        makeActiveRow(daySummaryChange);
        makeActiveRow(lastChange);
        makeActiveRow(statusExplanation);
        makeActiveRow(notificationWarning);
        mainScroll.getViewTreeObserver().addOnGlobalLayoutListener(spacingLayoutListener);
    }

    /**
     * Строка остаётся активным элементом для TalkBack: у неё есть ripple,
     * увеличенная область и тактильный отклик при переходе. Обработчик нажатия
     * намеренно не назначается: двойное касание не выполняет никакого действия.
     */
    private void makeActiveRow(TextView view) {
        Ui.makeActiveText(view);
    }

    private void setUpDrawer() {
        drawerBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                drawerLayout.closeDrawer(GravityCompat.START);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, drawerBackCallback);
        drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerSlide(@NonNull View drawerView, float slideOffset) {
                if (slideOffset > 0f) {
                    // Пока ящик открыт, TalkBack не должен уходить на карточку
                    // под ним, даже если анимация ещё не закончилась.
                    rootContent.setImportantForAccessibility(
                            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                    if (drawerBackCallback != null) {
                        drawerBackCallback.setEnabled(true);
                    }
                    if (!drawerItemSelected && drawerReturnFocus == null) {
                        drawerReturnFocus = menuButton;
                    }
                }
            }

            @Override
            public void onDrawerOpened(@NonNull View drawerView) {
                rootContent.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                if (drawerBackCallback != null) {
                    drawerBackCallback.setEnabled(true);
                }
                // TalkBack сразу попадает на первый пункт, а не ищет меню свайпами.
                final View first = menuLowVision;
                first.postDelayed(() -> {
                    if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                        ViewCompat.performAccessibilityAction(first,
                                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                    }
                }, DRAWER_FOCUS_DELAY_MS);
            }

            @Override
            public void onDrawerClosed(@NonNull View drawerView) {
                rootContent.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
                if (drawerBackCallback != null) {
                    drawerBackCallback.setEnabled(false);
                }
                boolean selected = drawerItemSelected;
                drawerItemSelected = false;
                View target = drawerReturnFocus;
                drawerReturnFocus = null;
                if (selected) {
                    return;
                }
                if (!isFinishing() && !isDestroyed()) {
                    getWindow().getDecorView().announceForAccessibility(
                            getString(R.string.menu_exit_announcement));
                }
                if (target == null || !target.isShown()) {
                    return;
                }
                target.postDelayed(() -> {
                    if (!drawerLayout.isDrawerOpen(GravityCompat.START)) {
                        ViewCompat.performAccessibilityAction(target,
                                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                    }
                }, DRAWER_EXIT_FOCUS_DELAY_MS);
            }
        });
    }

    private void openMenu() {
        drawerItemSelected = false;
        drawerReturnFocus = menuButton;
        rootContent.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        drawerLayout.openDrawer(GravityCompat.START);
    }

    /**
     * Пункт выбран: закрываем ящик без анимации, чтобы он не остался открытым
     * после возврата с другого экрана, и не возвращаем на него фокус TalkBack.
     */
    private void openFromMenu(Intent intent) {
        drawerItemSelected = true;
        drawerLayout.closeDrawer(GravityCompat.START, false);
        startActivity(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        notificationPermissionRequestInFlight = false;
        if (hasSensor) {
            // До первого ответа датчика показываем последний сохранённый снимок
            // и не считаем молчание датчика отказом: после перезагрузки ему
            // нужно время, чтобы снова начать присылать события.
            awaitingSensorResponse = true;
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
        refreshUi();
        handler.removeCallbacks(ticker);
        // Первое обновление — после отклика датчика (onSensorChanged) или по
        // истечении короткой паузы. Иначе при возврате с другого экрана мы
        // успеваем показать «Датчик не отвечает» по старому фоновому отсчёту.
        handler.postDelayed(ticker, SENSOR_RESPONSE_GRACE_MS);
        if (Prefs.sawOnboarding(this)) {
            maybeAskAltitudeNormPermission();
        }
        requestSummaryRefresh();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        if (sensorRegistered && sensorManager != null) {
            sensorManager.unregisterListener(this);
            sensorRegistered = false;
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(ticker);
        summaryGeneration++;
        summaryExecutor.shutdownNow();
        if (mainScroll != null) {
            ViewTreeObserver observer = mainScroll.getViewTreeObserver();
            if (observer.isAlive()) {
                observer.removeOnGlobalLayoutListener(spacingLayoutListener);
            }
        }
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

    /**
     * Читает историю за неделю в фоновом потоке и обновляет сводку за сутки и
     * последнее заметное изменение. Запросы нумеруются: устаревший результат
     * (например, после смены единиц или настроек) не должен попасть на экран.
     */
    private void requestSummaryRefresh() {
        final int generation = ++summaryGeneration;
        final long now = System.currentTimeMillis();
        final Context app = getApplicationContext();
        summaryExecutor.execute(() -> {
            if (generation != summaryGeneration) {
                return;
            }
            List<Sample> samples = PressureDb.get(app).loadSince(
                    now - Prefs.getHistoryRetention(app).windowMs());
            DaySummary day = DaySummary.compute(samples, now);
            LastNotableChange change = LastNotableChange.find(samples,
                    Prefs.getSegmentStart(app), now, Prefs.getSensitivity(app));
            TrendClimatology climatology = TrendClimatology.compute(samples, now);
            boolean hasSamples = !samples.isEmpty();
            if (generation != summaryGeneration) {
                return;
            }
            runOnUiThread(() -> {
                if (generation != summaryGeneration || isDestroyed()) {
                    return;
                }
                applySummary(day, change, climatology, hasSamples, now);
            });
        });
    }

    private void applySummary(DaySummary day, LastNotableChange change,
                              TrendClimatology climatology,
                              boolean hasSamples, long now) {
        trendClimatology = climatology;
        if (day == null || !day.hasSufficientCoverage()) {
            setTextIfChanged(daySummaryChange, getString(R.string.trend_day_insufficient));
        } else {
            String changeText = getString(R.string.trend_day_value,
                    AlertTexts.sentenceDelta(this, day.changeHpa()));
            setTextIfChanged(daySummaryChange, changeText);
        }
        setVisibilityIfChanged(daySummaryChange, View.VISIBLE);

        if (!hasSamples) {
            setVisibilityIfChanged(lastChange, View.GONE);
        } else if (change == null) {
            setTextIfChanged(lastChange, getString(R.string.last_change_none));
            setVisibilityIfChanged(lastChange, View.VISIBLE);
        } else {
            PressureUnit unit = Prefs.getPressureUnit(this);
            String amount = AlertTexts.formatNumber(this,
                    unit.fromHpa(Math.abs(change.deltaHpa)))
                    + " " + getString(unit.shortLabelRes);
            int template = change.deltaHpa < 0.0
                    ? R.string.last_change_fall : R.string.last_change_rise;
            String window = getString(change.windowHours == 1
                    ? R.string.window_hour : R.string.window_three_hours);
            String text = getString(template,
                    whenText(change.detectedAtMs, now), amount) + " " + window + ".";
            setTextIfChanged(lastChange, text);
            setVisibilityIfChanged(lastChange, View.VISIBLE);
        }
        // Контекст к строкам тренда пришёл из того же фонового снимка истории.
        // Перерисовываем карточку с новым контекстом; setTextIfChanged не
        // рассылает лишних событий для строк, которые не изменились.
        refreshUi();
    }

    /**
     * Метка времени для последнего обновления или заметного изменения:
     * «сегодня в 04:10», «вчера в 18:40» или «23 декабря в 18:40».
     */
    private String whenText(long timestampMs, long nowMs) {
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMs);
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(timestampMs);
        String time = Ui.formatTime(timestampMs);
        if (sameDay(now, then)) {
            return getString(R.string.when_today, time);
        }
        Calendar yesterday = (Calendar) now.clone();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(yesterday, then)) {
            return getString(R.string.when_yesterday, time);
        }
        String date = new SimpleDateFormat("d MMMM", Locale.forLanguageTag("ru-RU"))
                .format(new Date(timestampMs));
        return getString(R.string.when_date, date, time);
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /**
     * Если содержимое карточки перестало помещаться в видимую область,
     * автоматически уменьшаем только вертикальные промежутки и поля. Размеры
     * текста, минимальные высоты активных строк и кнопок не меняются. В режиме
     * слабовидящих отступы не уплотняются: там по-прежнему помогает прокрутка.
     */
    private void adjustSpacingToViewport() {
        if (!hasSensor || mainScroll == null || mainContent == null
                || contentRoot == null || Prefs.isLowVision(this)) {
            return;
        }
        if (mainContent.getVisibility() != View.VISIBLE) {
            return;
        }
        int available = mainScroll.getHeight();
        int needed = contentRoot.getPaddingTop() + mainContent.getHeight()
                + contentRoot.getPaddingBottom();
        if (available <= 0 || needed <= 0) {
            return;
        }
        if (!compactSpacing) {
            if (needed <= available) {
                return;
            }
            applyCompactSpacing(true);
        } else {
            int normalNeeded = needed + compactSavedContentPx;
            int normalAvailable = available - compactSavedViewportPx;
            if (normalNeeded + Ui.dp(this, 8) <= normalAvailable) {
                applyCompactSpacing(false);
            }
        }
    }

    private void applyCompactSpacing(boolean compact) {
        int contentSaved = 0;
        int viewportSaved = 0;

        viewportSaved += setVerticalPadding(appTitle, 12, 0, 6, 0, compact);
        viewportSaved += setVerticalPadding(topBar, 12, 8, 6, 4, compact);

        contentSaved += setVerticalPadding(contentRoot, 8, 8, 4, 4, compact);
        contentSaved += setTopMargin(statusCard, 16, 8, compact);
        contentSaved += setCardVerticalPadding(compact);
        contentSaved += setTopMargin(statusTitle, 8, 4, compact);
        contentSaved += setTopMargin(altitudeNormText, 8, 4, compact);
        contentSaved += setTopMargin(lastUpdated, 8, 4, compact);
        contentSaved += setTopMargin(trendHeading, 16, 8, compact);
        contentSaved += setTopMargin(trendOneHour, 8, 4, compact);
        contentSaved += setTopMargin(trendThreeHours, 4, 2, compact);
        contentSaved += setTopMargin(daySummaryChange, 12, 6, compact);
        contentSaved += setTopMargin(lastChange, 8, 4, compact);
        contentSaved += setTopMargin(statusExplanation, 16, 8, compact);
        contentSaved += setTopMargin(notificationWarning, 12, 6, compact);
        contentSaved += setTopMargin(openNotificationSettingsButton, 8, 4, compact);

        compactSpacing = compact;
        compactSavedContentPx = compact ? contentSaved : 0;
        compactSavedViewportPx = compact ? viewportSaved : 0;
        mainScroll.requestLayout();
    }

    private int setVerticalPadding(View view, int normalTop, int normalBottom,
                                   int compactTop, int compactBottom, boolean compact) {
        int top = Ui.dp(this, compact ? compactTop : normalTop);
        int bottom = Ui.dp(this, compact ? compactBottom : normalBottom);
        view.setPadding(view.getPaddingLeft(), top, view.getPaddingRight(), bottom);
        return Ui.dp(this, normalTop) + Ui.dp(this, normalBottom) - top - bottom;
    }

    private int setTopMargin(View view, int normalDp, int compactDp, boolean compact) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        lp.topMargin = Ui.dp(this, compact ? compactDp : normalDp);
        view.setLayoutParams(lp);
        return Ui.dp(this, normalDp) - lp.topMargin;
    }

    private int setCardVerticalPadding(boolean compact) {
        int top = Ui.dp(this, compact ? 12 : 20);
        cardContent.setPadding(cardContent.getPaddingLeft(), top,
                cardContent.getPaddingRight(), top);
        return 2 * (Ui.dp(this, 20) - top);
    }

    private void refreshUi() {
        if (!hasSensor || engine == null) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean waitingForSensor = awaitingSensorResponse;
        TrendSnapshot snapshot = waitingForSensor
                ? engine.getRestoredSnapshot(now) : engine.getSnapshot(now);
        // Восстановленный снимок оцениваем по его собственным окнам, чтобы
        // заголовок карточки соответствовал показанным изменениям давления.
        AlertState displayState = waitingForSensor
                ? AlertEvaluator.rawForDisplay(snapshot, Prefs.getSensitivity(this))
                : engine.getDisplayState(now, true);
        AlertState cardState = displayState;

        String title;
        String explanation;
        String pressureText;
        String updatedText = "";

        boolean stale = !waitingForSensor && snapshot.hasReading()
                && snapshot.latestAgeMs(now) > PressureEngine.STALE_AFTER_MS;
        if (SensorFailurePolicy.shouldMarkForegroundFailure(sensorRegistered,
                Prefs.isMonitoringEnabled(this), Prefs.getSensorFailureAt(this),
                snapshot.hasReading(),
                snapshot.latestAgeMs(now), waitingForSensor)) {
            // Пока главный экран открыт, слушатель датчика зарегистрирован и
            // события должны идти каждые несколько секунд. Две минуты тишины
            // здесь — настоящий отказ; в фоне тот же возраст показания ничего
            // не говорит, поэтому уведомление помечается только из этого места
            // или из неудачного фонового замера.
            Prefs.setSensorFailureAt(this, now);
            PressureMonitorService.refreshMonitorNotification(this);
        }
        String altitudeLine = buildAltitudeText();
        if (!snapshot.hasReading()) {
            title = getString(R.string.status_waiting_title);
            explanation = getString(R.string.status_waiting_explanation);
            pressureText = getString(R.string.status_waiting_value);
            cardState = AlertState.NONE;
        } else {
            pressureText = AlertTexts.valueWithUnit(this, snapshot.latestHpa);
            updatedText = getString(R.string.last_updated_at,
                    whenText(snapshot.latestTimestampMs, now));
            if (stale) {
                title = getString(R.string.status_stale_title);
                explanation = getString(R.string.status_stale_explanation);
                cardState = AlertState.NONE;
            } else {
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

        setTextIfChanged(statusTitle, title);
        setTextIfChanged(pressureValue, pressureText);
        setTextIfChanged(altitudeNormText, altitudeLine);
        setVisibilityIfChanged(altitudeNormText,
                altitudeLine.isEmpty() ? View.GONE : View.VISIBLE);
        setTextIfChanged(lastUpdated, updatedText);
        setVisibilityIfChanged(lastUpdated, updatedText.isEmpty() ? View.GONE : View.VISIBLE);
        setTextIfChanged(statusExplanation, explanation);
        setVisibilityIfChanged(statusExplanation, explanation.isEmpty() ? View.GONE : View.VISIBLE);
        // Не трогаем оформление и не шлём accessibility-события каждые 5 секунд,
        // если состояние не изменилось: TalkBack не должен просыпаться впустую.
        if (lastCardState != cardState) {
            Ui.styleStatusCard(this, statusCard, statusTitle, pressureValue,
                    statusExplanation, cardState);
            Ui.RiskPalette palette = Ui.riskPalette(this, cardState);
            trendOneHour.setTextColor(palette.body);
            trendThreeHours.setTextColor(palette.body);
            lastUpdated.setTextColor(palette.body);
            lastCardState = cardState;
        }

        int hourPercentile = trendClimatology == null
                ? -1 : trendClimatology.percentile1h(snapshot.delta1h);
        int threeHourPercentile = trendClimatology == null
                ? -1 : trendClimatology.percentile3h(snapshot.delta3h);
        setTextIfChanged(trendOneHour,
                AlertTexts.mainTrendHour(this, snapshot.delta1h, hourPercentile));
        setTextIfChanged(trendThreeHours,
                AlertTexts.mainTrendThreeHours(this, snapshot.delta3h, threeHourPercentile));

        boolean monitoringOn = Prefs.isMonitoringEnabled(this);
        setTextIfChanged(monitorButton, getText(monitoringOn
                ? R.string.monitor_button_stop : R.string.monitor_button_start));
        setContentDescriptionIfChanged(monitorButton, getString(monitoringOn
                ? R.string.monitor_button_stop : R.string.monitor_button_start));

        boolean notificationsDenied = !MonitorController.hasNotificationPermission(this);
        setVisibilityIfChanged(notificationWarning,
                notificationsDenied ? View.VISIBLE : View.GONE);
        setVisibilityIfChanged(openNotificationSettingsButton,
                notificationsDenied ? View.VISIBLE : View.GONE);
    }

    private String buildAltitudeText() {
        if (!Prefs.isAltitudeNormEnabled(this)) {
            return "";
        }
        if (!AltitudeLocator.hasPreciseLocationPermission(this)) {
            return getString(R.string.altitude_norm_permission_needed);
        }
        if (!AltitudeLocator.isLocationEnabled(this)) {
            return getString(R.string.altitude_norm_location_off);
        }
        double altitude = Prefs.getAltitudeMeters(this);
        if (Double.isNaN(altitude) || Prefs.getAltitudeTimeMs(this) <= 0L) {
            return AltitudeLocator.isPending()
                    ? getString(R.string.altitude_norm_locating)
                    : getString(R.string.altitude_norm_unavailable);
        }
        return getString(R.string.altitude_basis_line,
                String.valueOf(Math.round(altitude)));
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
            if (PressureEngine.isPlausiblePressure(value)) {
                awaitingSensorResponse = false;
            }
            boolean accepted = engine.acceptReading(value, System.currentTimeMillis());
            // Не ждём следующего тика: отклик датчика сразу обновляет карточку.
            // Это происходит и тогда, когда запись пропущена как слишком частая:
            // сам датчик при этом ответил, и сообщение об отказе не нужно.
            refreshUi();
            if (accepted) {
                requestSummaryRefresh();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Достаточно собственного временного ряда; см. PressureMonitorService.
    }
}
