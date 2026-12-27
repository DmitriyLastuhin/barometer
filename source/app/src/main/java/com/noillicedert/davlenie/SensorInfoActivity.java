package com.noillicedert.davlenie;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.Locale;

/**
 * Экран «О датчике давления»: характеристики встроенного барометра и короткая
 * проверка. Показывает только то, что сообщают Android и сам датчик;
 * тест не записывает показания в историю и не меняет наблюдение.
 */
public final class SensorInfoActivity extends BaseActivity implements SensorEventListener {
    private static final long TEST_DURATION_MS = 5_000L;
    private static final int TEST_PERIOD_US = 200_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable testTimeout = this::finishSensorTest;

    private SensorManager sensorManager;
    private Sensor pressureSensor;
    private SensorProbe probe;
    private boolean testRunning;

    private MaterialButton testButton;
    private TextView testResult;
    private LinearLayout appDetails;
    private LinearLayout details;
    private View appHeading;
    private View detailsHeading;
    private View testHeading;
    private View testDescription;
    private View missingText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sensor_info);
        // Как в «Настройках» и «Истории»: pane title заставлял бы TalkBack
        // выделять весь прокручиваемый контейнер одним пунктом. Вместо него
        // заголовок «О датчике давления» и названия разделов размечены как heading.
        setUpScreen(R.string.sensor_info_title, false);

        ((MaterialButton) findViewById(R.id.backButton)).setOnClickListener(v -> finish());
        testButton = findViewById(R.id.testSensorButton);
        testResult = findViewById(R.id.sensorTestResult);
        appDetails = findViewById(R.id.sensorAppDetails);
        details = findViewById(R.id.sensorDetails);
        appHeading = findViewById(R.id.sensorAppHeading);
        detailsHeading = findViewById(R.id.sensorDetailsHeading);
        testHeading = findViewById(R.id.sensorTestHeading);
        testDescription = findViewById(R.id.sensorTestDescription);
        missingText = findViewById(R.id.sensorInfoMissing);
        testButton.setOnClickListener(v -> startSensorTest());

        markHeadings();
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        pressureSensor = sensorManager == null
                ? null : sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE);

        if (pressureSensor == null) {
            showMissingSensor();
        } else {
            fillAppDetails();
            fillSensorDetails();
        }
        activateTextBlocks(findViewById(R.id.contentRoot));
    }

    private void markHeadings() {
        int[] ids = {
                R.id.sensorInfoTitle,
                R.id.sensorAppHeading,
                R.id.sensorDetailsHeading,
                R.id.sensorTestHeading
        };
        for (int id : ids) {
            Ui.markAsAccessibilityHeading(findViewById(id));
        }
    }

    private void showMissingSensor() {
        missingText.setVisibility(View.VISIBLE);
        appHeading.setVisibility(View.GONE);
        appDetails.setVisibility(View.GONE);
        detailsHeading.setVisibility(View.GONE);
        details.setVisibility(View.GONE);
        testHeading.setVisibility(View.GONE);
        testDescription.setVisibility(View.GONE);
        testButton.setVisibility(View.GONE);
        testResult.setVisibility(View.GONE);
    }

    private void fillAppDetails() {
        List<Sensor> pressureSensors = sensorManager.getSensorList(Sensor.TYPE_PRESSURE);
        addRow(appDetails, getString(R.string.sensor_sensors_found, pressureSensors.size()));
        addRow(appDetails, getString(Prefs.isMonitoringEnabled(this)
                ? R.string.sensor_monitoring_on : R.string.sensor_monitoring_off));
        TrendSnapshot snapshot = PressureEngine.get(this).getSnapshot(System.currentTimeMillis());
        if (snapshot.hasReading()) {
            addRow(appDetails, getString(R.string.sensor_last_reading,
                    AlertTexts.valueWithUnit(this, snapshot.latestHpa),
                    Ui.formatTime(snapshot.latestTimestampMs)));
        } else {
            addRow(appDetails, getString(R.string.sensor_no_reading));
        }
    }

    private void fillSensorDetails() {
        Sensor sensor = pressureSensor;
        addRow(details, row(R.string.sensor_name_label, safe(sensor.getName())));
        addRow(details, row(R.string.sensor_vendor_label, safe(sensor.getVendor())));
        addRow(details, row(R.string.sensor_version_label, String.valueOf(sensor.getVersion())));
        String stringType = sensor.getStringType();
        String typeText = stringType == null || stringType.isEmpty()
                ? getString(R.string.sensor_type_value_no_name, sensor.getType())
                : getString(R.string.sensor_type_value, stringType, sensor.getType());
        addRow(details, row(R.string.sensor_type_label, typeText));
        addRow(details, row(R.string.sensor_mode_label, modeLabel(sensor.getReportingMode())));

        float maxRange = sensor.getMaximumRange();
        addRow(details, row(R.string.sensor_max_range_label, finitePositive(maxRange)
                ? getString(R.string.sensor_hpa_and_mmhg,
                fmtTrim(maxRange, 2),
                fmtTrim(maxRange * PressureUnit.MMHG_PER_HPA, 1))
                : getString(R.string.sensor_unknown)));

        float resolution = sensor.getResolution();
        addRow(details, row(R.string.sensor_resolution_label, finitePositive(resolution)
                ? getString(R.string.sensor_hpa_and_mmhg,
                fmtTrim(resolution, 4),
                fmtTrim(resolution * PressureUnit.MMHG_PER_HPA, 5))
                : getString(R.string.sensor_unknown)));

        float power = sensor.getPower();
        addRow(details, row(R.string.sensor_power_label, finitePositive(power)
                ? getString(R.string.sensor_power_value, fmtTrim(power, 3))
                : getString(R.string.sensor_unknown)));

        int minDelay = sensor.getMinDelay();
        addRow(details, row(R.string.sensor_min_delay_label, minDelay > 0
                ? getString(R.string.sensor_min_delay_value,
                formatDelayUs(minDelay), fmtTrim(1_000_000.0 / minDelay, 2))
                : getString(R.string.sensor_unknown)));

        int maxDelay = sensor.getMaxDelay();
        addRow(details, row(R.string.sensor_max_delay_label, maxDelay > 0
                ? getString(R.string.sensor_max_delay_value,
                formatDelayUs(maxDelay), fmtTrim(1_000_000.0 / maxDelay, 2))
                : getString(R.string.sensor_unknown)));

        addRow(details, row(R.string.sensor_wakeup_label,
                getString(sensor.isWakeUpSensor() ? R.string.sensor_yes : R.string.sensor_no)));

        int fifoMax = sensor.getFifoMaxEventCount();
        addRow(details, row(R.string.sensor_fifo_label, fifoMax > 0
                ? getString(R.string.sensor_fifo_value, fifoMax, sensor.getFifoReservedEventCount())
                : getString(R.string.sensor_fifo_none)));

        addRow(details, row(R.string.sensor_dynamic_label,
                getString(sensor.isDynamicSensor() ? R.string.sensor_yes : R.string.sensor_no)));
    }

    private String modeLabel(int mode) {
        switch (mode) {
            case Sensor.REPORTING_MODE_CONTINUOUS:
                return getString(R.string.sensor_mode_continuous);
            case Sensor.REPORTING_MODE_ON_CHANGE:
                return getString(R.string.sensor_mode_on_change);
            case Sensor.REPORTING_MODE_ONE_SHOT:
                return getString(R.string.sensor_mode_one_shot);
            case Sensor.REPORTING_MODE_SPECIAL_TRIGGER:
                return getString(R.string.sensor_mode_special);
            default:
                return getString(R.string.sensor_mode_unknown);
        }
    }

    private static String safe(String value) {
        return value == null || value.isEmpty() ? "—" : value;
    }

    private static boolean finitePositive(float value) {
        return Float.isFinite(value) && value > 0f;
    }

    private String row(int labelRes, String value) {
        return getString(R.string.sensor_row, getString(labelRes), value);
    }

    private void addRow(LinearLayout container, CharSequence text) {
        TextView row = new TextView(this);
        row.setText(text);
        row.setTextAppearance(R.style.TextAppearance_Davlenie_Body);
        int padH = Ui.dp(this, 4);
        int padV = Ui.dp(this, 8);
        row.setPadding(padH, padV, padH, padV);
        container.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    /** Статические тексты без заголовков — активные элементы TalkBack без действия. */
    private void activateTextBlocks(View view) {
        if (view instanceof MaterialButton) {
            return;
        }
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            if (!text.isAccessibilityHeading()) {
                Ui.makeActiveText(text);
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                activateTextBlocks(group.getChildAt(i));
            }
        }
    }

    private static String fmtTrim(double value, int decimals) {
        String s = String.format(Locale.ROOT, "%." + decimals + "f", value);
        if (s.indexOf('.') >= 0) {
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return s.replace('.', ',');
    }

    private static String formatDelayUs(long micros) {
        if (micros >= 1_000_000L) {
            return fmtTrim(micros / 1_000_000.0, 2) + " с";
        }
        if (micros >= 1_000L) {
            return fmtTrim(micros / 1_000.0, 2) + " мс";
        }
        return micros + " мкс";
    }

    private static String formatSeconds(long millis) {
        if (millis <= 0L) {
            return "0 с";
        }
        if (millis < 1_000L) {
            return fmtTrim(millis / 1_000.0, 3) + " с";
        }
        return fmtTrim(millis / 1_000.0, 2) + " с";
    }

    private void startSensorTest() {
        if (pressureSensor == null || sensorManager == null || testRunning) {
            return;
        }
        handler.removeCallbacks(testTimeout);
        long startedAtNanos = SystemClock.elapsedRealtimeNanos();
        if (!sensorManager.registerListener(this, pressureSensor,
                TEST_PERIOD_US, handler)) {
            probe = null;
            String failed = getString(R.string.sensor_test_register_failed);
            testResult.setText(failed);
            testResult.announceForAccessibility(failed);
            return;
        }
        probe = new SensorProbe(startedAtNanos);
        testRunning = true;
        testButton.setEnabled(false);
        String running = getString(R.string.sensor_test_running);
        testResult.setText(running);
        testResult.announceForAccessibility(running);
        handler.postDelayed(testTimeout, TEST_DURATION_MS);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!testRunning || probe == null || event == null || event.sensor == null
                || event.sensor.getType() != Sensor.TYPE_PRESSURE
                || event.values == null || event.values.length == 0) {
            return;
        }
        float value = event.values[0];
        if (!Float.isFinite(value)) {
            return;
        }
        probe.add(value, event.timestamp, event.accuracy);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (testRunning && probe != null && sensor != null
                && sensor.getType() == Sensor.TYPE_PRESSURE) {
            probe.setAccuracy(accuracy);
        }
    }

    private void finishSensorTest() {
        if (!testRunning) {
            return;
        }
        handler.removeCallbacks(testTimeout);
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        testRunning = false;
        testButton.setEnabled(pressureSensor != null);
        SensorProbe finished = probe;
        probe = null;
        String message;
        if (finished == null || !finished.hasResponse()) {
            message = getString(R.string.sensor_test_no_reading);
        } else {
            message = describeProbe(finished);
        }
        testResult.setText(message);
        testResult.announceForAccessibility(message);
    }

    private String describeProbe(SensorProbe finished) {
        int count = finished.count();
        String countText = getResources().getQuantityString(
                R.plurals.sensor_test_readings, count, count);
        String accuracySuffix = accuracySuffix(finished);
        if (count == 1) {
            return getString(R.string.sensor_test_success_single, countText,
                    AlertTexts.sentenceValue(this, finished.averageHpa()),
                    formatSeconds(finished.firstResponseMs()), accuracySuffix);
        }
        return getString(R.string.sensor_test_success, countText,
                AlertTexts.sentenceValue(this, finished.averageHpa()),
                AlertTexts.sentenceValue(this, finished.minHpa()),
                AlertTexts.sentenceValue(this, finished.maxHpa()),
                formatSeconds(finished.firstResponseMs()),
                formatSeconds(finished.averageIntervalMs()),
                accuracySuffix);
    }

    private String accuracySuffix(SensorProbe finished) {
        if (!finished.hasAccuracy()) {
            return "";
        }
        int labelRes;
        switch (finished.accuracy()) {
            case SensorManager.SENSOR_STATUS_ACCURACY_HIGH:
                labelRes = R.string.sensor_accuracy_high;
                break;
            case SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM:
                labelRes = R.string.sensor_accuracy_medium;
                break;
            case SensorManager.SENSOR_STATUS_ACCURACY_LOW:
                labelRes = R.string.sensor_accuracy_low;
                break;
            case SensorManager.SENSOR_STATUS_UNRELIABLE:
                labelRes = R.string.sensor_accuracy_unreliable;
                break;
            case SensorManager.SENSOR_STATUS_NO_CONTACT:
                labelRes = R.string.sensor_accuracy_no_contact;
                break;
            default:
                labelRes = R.string.sensor_accuracy_unknown;
                break;
        }
        return "\n" + getString(R.string.sensor_test_accuracy, getString(labelRes));
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (testRunning) {
            cancelSensorTest();
        }
    }

    private void cancelSensorTest() {
        handler.removeCallbacks(testTimeout);
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        testRunning = false;
        probe = null;
        testButton.setEnabled(pressureSensor != null);
        testResult.setText(R.string.sensor_test_interrupted);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(testTimeout);
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        super.onDestroy();
    }
}
