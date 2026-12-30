package com.noillicedert.davlenie;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Текстовая история за сутки и неделю. График не нужен: всё читается словами. */
public final class HistoryActivity extends BaseActivity {
    private static final long HOUR_MS = 60L * 60L * 1000L;
    private static final long DAY_MS = 24L * HOUR_MS;
    private static final int REQUEST_EXPORT_HISTORY = 4201;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private int loadGeneration;
    private LinearLayout historyBody;
    private TextView historyEmpty;
    private TextView historySummary;
    private LinearLayout historyHourly;
    private LinearLayout historyDaily;
    private MaterialButton exportHistoryButton;
    private TextView exportStatus;
    private boolean exportBusy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);
        // Pane title делал весь прокручиваемый экран одним пунктом фокуса TalkBack.
        // Заголовок «Статистика показаний» уже есть на экране как отдельный heading.
        setUpScreen(R.string.history_pane_title, false);
        markHeadings();
        ((MaterialButton) findViewById(R.id.backButton)).setOnClickListener(v -> finish());
        historyBody = findViewById(R.id.historyBody);
        historyEmpty = findViewById(R.id.historyEmpty);
        historySummary = findViewById(R.id.historySummary);
        historyHourly = findViewById(R.id.historyHourly);
        historyDaily = findViewById(R.id.historyDaily);
        exportHistoryButton = findViewById(R.id.exportHistoryButton);
        exportStatus = findViewById(R.id.exportStatus);
        exportHistoryButton.setOnClickListener(v -> chooseExportDestination());
        activateTextBlocks(findViewById(R.id.contentRoot));
    }

    private void chooseExportDestination() {
        if (exportBusy) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/csv")
                .putExtra(Intent.EXTRA_TITLE,
                        HistoryCsv.suggestedFileName(System.currentTimeMillis(),
                                TimeZone.getDefault()));
        try {
            startActivityForResult(intent, REQUEST_EXPORT_HISTORY);
        } catch (ActivityNotFoundException e) {
            showExportStatus(getString(R.string.history_export_no_picker));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_EXPORT_HISTORY || resultCode != Activity.RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        writeExport(data.getData());
    }

    private void writeExport(Uri destination) {
        exportBusy = true;
        exportHistoryButton.setEnabled(false);
        showExportStatus(getString(R.string.history_export_saving));
        executor.execute(() -> {
            boolean ok = false;
            int count = 0;
            try {
                long now = System.currentTimeMillis();
                List<Sample> rows = PressureDb.get(this).loadSince(
                        now - Prefs.getHistoryRetention(this).windowMs());
                String csv = HistoryCsv.build(rows, TimeZone.getDefault());
                try (OutputStream out = getContentResolver()
                        .openOutputStream(destination, "wt")) {
                    if (out == null) {
                        throw new IOException("openOutputStream returned null");
                    }
                    out.write(csv.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
                count = rows.size();
                ok = true;
            } catch (IOException | RuntimeException e) {
                Log.w("BarometerExport", "History export failed", e);
            }
            final boolean succeeded = ok;
            final int exported = count;
            runOnUiThread(() -> {
                if (isDestroyed()) {
                    return;
                }
                exportBusy = false;
                exportHistoryButton.setEnabled(true);
                if (succeeded) {
                    showExportStatus(getString(R.string.history_export_success, exported));
                } else {
                    showExportStatus(getString(R.string.history_export_failed));
                }
            });
        });
    }

    private void showExportStatus(String message) {
        exportStatus.setText(message);
        exportStatus.setVisibility(View.VISIBLE);
    }

    /** Статические тексты истории без заголовков — активные элементы без действия. */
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

    private void markHeadings() {
        int[] ids = {
                R.id.historyTitle,
                R.id.summaryHeading,
                R.id.hourlyHeading,
                R.id.dailyHeading,
                R.id.historyComparisonHeading
        };
        for (int id : ids) {
            Ui.markAsAccessibilityHeading(findViewById(id));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        HistoryRetention retention = Prefs.getHistoryRetention(this);
        ((TextView) findViewById(R.id.dailyHeading)).setText(
                getString(R.string.history_daily_heading_period, retention.days));
        loadHistory();
    }

    @Override
    protected void onDestroy() {
        loadGeneration++;
        executor.shutdownNow();
        super.onDestroy();
    }

    private void loadHistory() {
        final int generation = ++loadGeneration;
        final long now = System.currentTimeMillis();
        final long windowMs = Prefs.getHistoryRetention(this).windowMs();
        executor.execute(() -> {
            List<Sample> week = PressureDb.get(this).loadSince(now - windowMs);
            runOnUiThread(() -> {
                if (generation != loadGeneration || isDestroyed()) {
                    return;
                }
                render(now, week);
            });
        });
    }

    private void render(long now, List<Sample> week) {
        historyHourly.removeAllViews();
        historyDaily.removeAllViews();
        if (week == null || week.isEmpty()) {
            historyBody.setVisibility(View.GONE);
            historyEmpty.setVisibility(View.VISIBLE);
            return;
        }
        historyEmpty.setVisibility(View.GONE);
        historyBody.setVisibility(View.VISIBLE);

        List<Sample> day = new ArrayList<>();
        for (Sample s : week) {
            if (s.timestampMs >= now - DAY_MS && s.timestampMs <= now + 60_000L) {
                day.add(s);
            }
        }
        renderSummary(day);

        if (day.isEmpty()) {
            addMessage(historyHourly, getString(R.string.history_no_hourly));
        } else {
            renderHourly(day);
        }
        renderDaily(week);
        renderComparison(now, week);
    }

    private void renderComparison(long now, List<Sample> stored) {
        TextView out = findViewById(R.id.historyComparison);
        HistoryComparison comparison = HistoryComparison.compute(
                stored, now, Prefs.getPressureUnit(this));
        if (comparison == null) {
            out.setText(R.string.history_comparison_insufficient);
            return;
        }
        StringBuilder text = new StringBuilder();
        text.append(getString(R.string.history_comparison_current,
                AlertTexts.sentenceValue(this, comparison.currentMeanHpa)));
        text.append('\n').append(getString(R.string.history_comparison_previous,
                AlertTexts.sentenceValue(this, comparison.previousMeanHpa)));
        text.append('\n').append(getString(R.string.history_comparison_previous_count,
                comparison.previousCount));
        text.append('\n').append(getString(R.string.history_comparison_delta,
                AlertTexts.sentenceDelta(this,
                        comparison.currentMeanHpa - comparison.previousMeanHpa)));
        text.append('\n').append(getString(R.string.history_comparison_rank,
                comparison.previousHigherCount, comparison.previousCount,
                comparison.previousLowerCount, comparison.previousEqualCount));
        if (comparison.previousHigherCount == comparison.previousCount) {
            text.append('\n').append(getString(R.string.history_comparison_lowest));
        } else if (comparison.previousLowerCount == comparison.previousCount) {
            text.append('\n').append(getString(R.string.history_comparison_highest));
        }
        out.setText(text.toString());
    }

    private void renderSummary(List<Sample> day) {
        if (day.isEmpty()) {
            historySummary.setText(R.string.history_no_day);
            return;
        }
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (Sample s : day) {
            min = Math.min(min, s.hpa);
            max = Math.max(max, s.hpa);
        }
        Sample first = day.get(0);
        Sample last = day.get(day.size() - 1);
        double change = last.hpa - first.hpa;
        String time = Ui.formatTime(last.timestampMs);
        String text = getString(R.string.history_summary_min_max,
                AlertTexts.sentenceValue(this, min), AlertTexts.sentenceValue(this, max))
                + "\n" + getString(R.string.history_summary_change,
                AlertTexts.sentenceDelta(this, change))
                + "\n" + getString(R.string.history_summary_latest,
                AlertTexts.sentenceValue(this, last.hpa), time);
        historySummary.setText(text);
    }

    private void renderHourly(List<Sample> day) {
        SimpleDateFormat labelFormat = new SimpleDateFormat("d MMMM, HH:mm", new Locale("ru"));
        Map<Integer, Acc> groups = new LinkedHashMap<>();
        Calendar cal = Calendar.getInstance();
        for (Sample s : day) {
            cal.setTimeInMillis(s.timestampMs);
            int key = cal.get(Calendar.YEAR) * 100_000
                    + cal.get(Calendar.DAY_OF_YEAR) * 100
                    + cal.get(Calendar.HOUR_OF_DAY);
            Acc acc = groups.get(key);
            if (acc == null) {
                Calendar hourStart = (Calendar) cal.clone();
                hourStart.set(Calendar.MINUTE, 0);
                hourStart.set(Calendar.SECOND, 0);
                hourStart.set(Calendar.MILLISECOND, 0);
                acc = new Acc(labelFormat.format(hourStart.getTime()));
                groups.put(key, acc);
            }
            acc.add(s.timestampMs, s.hpa);
        }
        for (Acc acc : groups.values()) {
            // В фоне показания приходят примерно раз в 15–26 минут, поэтому
            // за час их обычно всего несколько. Показываем каждый час, где
            // есть хотя бы одно сохранённое показание: иначе почти вся
            // фоновая история скрывалась бы из списка.
            if (acc.samples.isEmpty()) {
                continue;
            }
            String row = getString(R.string.history_hour_row, acc.label,
                    AlertTexts.valueWithUnit(this, acc.average()));
            historyHourly.addView(Ui.historyRow(this, row));
        }
    }

    private void renderDaily(List<Sample> week) {
        SimpleDateFormat labelFormat = new SimpleDateFormat("d MMMM", new Locale("ru"));
        Map<Integer, Acc> groups = new LinkedHashMap<>();
        Calendar cal = Calendar.getInstance();
        for (Sample s : week) {
            cal.setTimeInMillis(s.timestampMs);
            int key = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR);
            Acc acc = groups.get(key);
            if (acc == null) {
                acc = new Acc(labelFormat.format(new Date(s.timestampMs)));
                groups.put(key, acc);
            }
            acc.add(s.timestampMs, s.hpa);
        }
        if (groups.isEmpty()) {
            addMessage(historyDaily, getString(R.string.history_no_daily));
            return;
        }
        for (Acc acc : groups.values()) {
            String row = getString(R.string.history_day_row, acc.label,
                    AlertTexts.valueWithUnit(this, acc.average()));
            historyDaily.addView(Ui.historyRow(this, row));
        }
    }

    private void addMessage(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextAppearance(R.style.TextAppearance_Davlenie_Body);
        tv.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        Ui.makeActiveText(tv);
        parent.addView(tv);
    }

    private static final class Acc {
        final String label;
        final List<Sample> samples = new ArrayList<>();

        Acc(String label) {
            this.label = label;
        }

        void add(long ts, double value) {
            samples.add(new Sample(ts, value));
        }

        double average() {
            return PressureAverage.timeWeightedMean(samples);
        }
    }
}
