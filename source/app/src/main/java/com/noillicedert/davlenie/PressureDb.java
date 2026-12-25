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
    private static final int DB_VERSION = 1;
    private static final String TABLE = "readings";
    private static final String COL_TS = "ts";
    private static final String COL_HPA = "hpa";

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
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Версия 1 — первая публичная схема. Будущие миграции добавлять сюда.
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

    public synchronized void deleteBefore(long beforeMs) {
        getWritableDatabase().delete(TABLE, COL_TS + " < ?",
                new String[]{Long.toString(beforeMs)});
    }

    public synchronized void clear() {
        getWritableDatabase().delete(TABLE, null, null);
    }
}
