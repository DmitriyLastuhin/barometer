package com.noillicedert.davlenie;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Локальный журнал фактически показанных предупреждений, новые сверху. */
public final class AlertJournalActivity extends BaseActivity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private int loadGeneration;
    private LinearLayout journalList;
    private TextView journalEmpty;
    private MaterialButton clearJournalButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_alert_journal);
        // Как у истории и настроек: без pane title, иначе TalkBack выделяет
        // весь прокручиваемый контейнер вместо заголовка и отдельных событий.
        setUpScreen(R.string.alert_journal_title, false);
        Ui.markAsAccessibilityHeading(findViewById(R.id.journalTitle));
        Ui.makeActiveText(findViewById(R.id.journalIntro));
        Ui.makeActiveText(findViewById(R.id.journalEmpty));
        journalList = findViewById(R.id.journalList);
        journalEmpty = findViewById(R.id.journalEmpty);
        clearJournalButton = findViewById(R.id.clearJournalButton);
        ((MaterialButton) findViewById(R.id.backButton)).setOnClickListener(v -> finish());
        clearJournalButton.setOnClickListener(v -> confirmClear());
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadJournal();
    }

    @Override
    protected void onDestroy() {
        loadGeneration++;
        executor.shutdownNow();
        super.onDestroy();
    }

    private void loadJournal() {
        final int generation = ++loadGeneration;
        executor.execute(() -> {
            List<AlertRecord> records = PressureDb.get(this)
                    .loadAlerts(AlertJournal.MAX_ENTRIES);
            runOnUiThread(() -> {
                if (generation != loadGeneration || isDestroyed()) {
                    return;
                }
                render(records);
            });
        });
    }

    private void render(List<AlertRecord> records) {
        journalList.removeAllViews();
        boolean empty = records.isEmpty();
        journalList.setVisibility(empty ? View.GONE : View.VISIBLE);
        journalEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        clearJournalButton.setEnabled(!empty);
        if (empty) {
            return;
        }
        TimeZone zone = TimeZone.getDefault();
        for (AlertRecord record : records) {
            journalList.addView(Ui.historyRow(this,
                    AlertJournal.describe(record, zone)));
        }
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_alert_journal_title)
                .setMessage(R.string.clear_alert_journal_message)
                .setPositiveButton(R.string.clear, (dialog, which) -> {
                    PressureDb.get(this).clearAlerts();
                    loadJournal();
                    Toast.makeText(this, R.string.alert_journal_cleared,
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
