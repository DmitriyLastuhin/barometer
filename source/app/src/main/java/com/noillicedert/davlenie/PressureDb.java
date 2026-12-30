package com.noillicedert.davlenie;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Локальная история показаний. Наружу ничего не передаётся. */
public final class PressureDb extends SQLiteOpenHelper {
    private static volatile PressureDb instance;

    private static final String DB_NAME = "pressure.db";
    private static final int DB_VERSION = 2;
    private static final String TABLE = "readings";
    private static final String COL_TS = "ts";
    private static final String COL_HPA = "hpa";
    private static final String TABLE_ALERTS = "alert_log";
    private static final String COL_ALERT_ID = "_id";
    private static final String COL_ALERT_TS = "ts";
    private static final String COL_ALERT_STATE = "state";
    private static final String COL_ALERT_TITLE = "title";
    private static final String COL_ALERT_BODY = "body";
    private static final String COL_ALERT_SOUND = "sound_requested";

    private PressureDb(Context c) {
        super(c.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    public static PressureDb get(Context c) {
        PressureDb local = instance;
        if (local == null) {
            synchronized (PressureDb.class) {
                local = instance;
                if (local == null) {
                    local = new PressureDb(c);
                    instance = local;
                }
            }
        }
        return local;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + COL_TS + " INTEGER PRIMARY KEY, "
                + COL_HPA + " REAL NOT NULL)");
        createAlertsTable(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Версия 1 — только readings. Версия 2 добавляет журнал предупреждений
        // без изменения и без потери сохранённой истории измерений.
        if (oldVersion < 2) {
            createAlertsTable(db);
        }
    }

    private static void createAlertsTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_ALERTS + " ("
                + COL_ALERT_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + COL_ALERT_TS + " INTEGER NOT NULL, "
                + COL_ALERT_STATE + " TEXT NOT NULL, "
                + COL_ALERT_TITLE + " TEXT NOT NULL, "
                + COL_ALERT_BODY + " TEXT NOT NULL, "
                + COL_ALERT_SOUND + " INTEGER NOT NULL DEFAULT 0)");
    }

    public synchronized void insert(long ts, double hpa) {
        ContentValues v = new ContentValues(2);
        v.put(COL_TS, ts);
        v.put(COL_HPA, hpa);
        getWritableDatabase().insertWithOnConflict(TABLE, null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized List<Sample> loadSince(long sinceMs) {
        List<Sample> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query(TABLE,
                new String[]{COL_TS, COL_HPA},
                COL_TS + " >= ?", new String[]{Long.toString(sinceMs)},
                null, null, COL_TS + " ASC")) {
            int iTs = c.getColumnIndexOrThrow(COL_TS);
            int iHpa = c.getColumnIndexOrThrow(COL_HPA);
            while (c.moveToNext()) {
                long ts = c.getLong(iTs);
                double hpa = c.getDouble(iHpa);
                if (Double.isFinite(hpa) && ts > 0L) {
                    out.add(new Sample(ts, hpa));
                }
            }
        }
        return out;
    }

    /**
     * Последнее сохранённое показание в пределах срока хранения истории.
     * Нужно после холодного старта, когда за последние шесть часов записей
     * нет, но более ранние показания ещё хранятся и должны быть восстановлены.
     */
    public synchronized Sample loadLatest(long fromMs, long toMs) {
        try (Cursor c = getReadableDatabase().query(TABLE,
                new String[]{COL_TS, COL_HPA},
                COL_TS + " >= ? AND " + COL_TS + " <= ? AND "
                        + COL_HPA + " >= 250.0 AND " + COL_HPA + " <= 1200.0",
                new String[]{Long.toString(fromMs), Long.toString(toMs)},
                null, null, COL_TS + " DESC", "1")) {
            if (c.moveToFirst()) {
                long ts = c.getLong(c.getColumnIndexOrThrow(COL_TS));
                double hpa = c.getDouble(c.getColumnIndexOrThrow(COL_HPA));
                if (ts > 0L && Double.isFinite(hpa)) {
                    return new Sample(ts, hpa);
                }
            }
        }
        return null;
    }

    public synchronized void deleteBefore(long beforeMs) {
        getWritableDatabase().delete(TABLE, COL_TS + " < ?",
                new String[]{Long.toString(beforeMs)});
    }

    public synchronized void clear() {
        getWritableDatabase().delete(TABLE, null, null);
    }

    /** Добавляет фактически показанное предупреждение и хранит последние 200. */
    public synchronized void insertAlert(long ts, AlertState state, String title,
                                         String body, boolean soundRequested) {
        if (state == null || state == AlertState.NONE || ts <= 0L) {
            return;
        }
        ContentValues v = new ContentValues(5);
        v.put(COL_ALERT_TS, ts);
        v.put(COL_ALERT_STATE, state.name());
        v.put(COL_ALERT_TITLE, title == null ? "" : title);
        v.put(COL_ALERT_BODY, body == null ? "" : body);
        v.put(COL_ALERT_SOUND, soundRequested ? 1 : 0);
        SQLiteDatabase db = getWritableDatabase();
        db.insertOrThrow(TABLE_ALERTS, null, v);
        db.execSQL("DELETE FROM " + TABLE_ALERTS + " WHERE " + COL_ALERT_ID
                + " NOT IN (SELECT " + COL_ALERT_ID + " FROM " + TABLE_ALERTS
                + " ORDER BY " + COL_ALERT_ID + " DESC LIMIT " + AlertJournal.MAX_ENTRIES + ")");
    }

    /** События от новых к старым; не больше заданного числа и общего лимита. */
    public synchronized List<AlertRecord> loadAlerts(int limit) {
        int safeLimit = Math.max(0, Math.min(limit, AlertJournal.MAX_ENTRIES));
        List<AlertRecord> out = new ArrayList<>();
        if (safeLimit == 0) {
            return out;
        }
        try (Cursor c = getReadableDatabase().query(TABLE_ALERTS,
                new String[]{COL_ALERT_TS, COL_ALERT_STATE, COL_ALERT_TITLE,
                        COL_ALERT_BODY, COL_ALERT_SOUND},
                null, null, null, null, COL_ALERT_TS + " DESC, " + COL_ALERT_ID + " DESC",
                Integer.toString(safeLimit))) {
            int iTs = c.getColumnIndexOrThrow(COL_ALERT_TS);
            int iState = c.getColumnIndexOrThrow(COL_ALERT_STATE);
            int iTitle = c.getColumnIndexOrThrow(COL_ALERT_TITLE);
            int iBody = c.getColumnIndexOrThrow(COL_ALERT_BODY);
            int iSound = c.getColumnIndexOrThrow(COL_ALERT_SOUND);
            while (c.moveToNext()) {
                long ts = c.getLong(iTs);
                AlertState state = AlertState.fromKey(c.getString(iState));
                if (ts > 0L && state != AlertState.NONE) {
                    out.add(new AlertRecord(ts, state, c.getString(iTitle),
                            c.getString(iBody), c.getInt(iSound) != 0));
                }
            }
        }
        return out;
    }

    public synchronized void clearAlerts() {
        getWritableDatabase().delete(TABLE_ALERTS, null, null);
    }
}
