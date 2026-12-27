package com.noillicedert.davlenie;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Текстовая история за сутки и неделю. График не нужен: всё читается словами. */
public final class HistoryActivity extends BaseActivity {
    private static final long HOUR_MS = 60L * 60L * 1000L;
    private static final long DAY_MS = 24L * HOUR_MS;
    private static final long WEEK_MS = 7L * DAY_MS;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private int loadGeneration;
    private LinearLayout historyBody;
    private TextView historyEmpty;
    private TextView historySummary;
    private LinearLayout historyHourly;
    private LinearLayout historyDaily;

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
        activateTextBlocks(findViewById(R.id.contentRoot));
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
                R.id.dailyHeading
        };
        for (int id : ids) {
            Ui.markAsAccessibilityHeading(findViewById(id));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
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
        executor.execute(() -> {
            List<Sample> week = PressureDb.get(this).loadSince(now - WEEK_MS);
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
            if (acc.count == 0) {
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
        double sum;
        int count;
        long firstTs;
        long lastTs;

        Acc(String label) {
            this.label = label;
        }

        void add(long ts, double value) {
            sum += value;
            count++;
            if (firstTs == 0L || ts < firstTs) {
                firstTs = ts;
            }
            if (ts > lastTs) {
                lastTs = ts;
            }
        }

        double average() {
            return count == 0 ? Double.NaN : sum / count;
        }
    }
}
