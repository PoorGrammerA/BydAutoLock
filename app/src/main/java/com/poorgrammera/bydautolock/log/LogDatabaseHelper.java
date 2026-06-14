package com.poorgrammera.bydautolock.log;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

public class LogDatabaseHelper extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "byd_autolock_logs.db";
    private static final int DATABASE_VERSION = 1;
    
    private static final String TABLE_LOGS = "logs";
    private static final String KEY_ID = "id";
    private static final String KEY_TIMESTAMP = "timestamp";
    private static final String KEY_TAG = "tag";
    private static final String KEY_MESSAGE = "message";

    private static LogDatabaseHelper instance;

    public static synchronized LogDatabaseHelper getInstance(Context context) {
        if (instance == null) {
            instance = new LogDatabaseHelper(context.getApplicationContext());
        }
        return instance;
    }

    private LogDatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        String createTable = "CREATE TABLE " + TABLE_LOGS + "("
                + KEY_ID + " INTEGER PRIMARY KEY AUTOINCREMENT,"
                + KEY_TIMESTAMP + " INTEGER,"
                + KEY_TAG + " TEXT,"
                + KEY_MESSAGE + " TEXT"
                + ")";
        db.execSQL(createTable);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_LOGS);
        onCreate(db);
    }

    public synchronized void insertLog(String tag, String message) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(KEY_TIMESTAMP, System.currentTimeMillis());
        values.put(KEY_TAG, tag);
        values.put(KEY_MESSAGE, message);
        db.insert(TABLE_LOGS, null, values);

        // Limit count to 5000 to keep DB size under 1MB
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_LOGS, null);
        int count = 0;
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                count = cursor.getInt(0);
            }
            cursor.close();
        }
        if (count > 5000) {
            int toDelete = count - 5000 + 1000;
            db.execSQL("DELETE FROM " + TABLE_LOGS + " WHERE " + KEY_ID + " IN (SELECT " + KEY_ID + " FROM " + TABLE_LOGS + " ORDER BY " + KEY_ID + " ASC LIMIT " + toDelete + ")");
        }
    }

    public synchronized List<LogEntry> getAllLogs() {
        List<LogEntry> logList = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(TABLE_LOGS, null, null, null, null, null, KEY_TIMESTAMP + " DESC");
        if (cursor != null) {
            int idxId = cursor.getColumnIndex(KEY_ID);
            int idxTime = cursor.getColumnIndex(KEY_TIMESTAMP);
            int idxTag = cursor.getColumnIndex(KEY_TAG);
            int idxMsg = cursor.getColumnIndex(KEY_MESSAGE);
            
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idxId);
                long timestamp = cursor.getLong(idxTime);
                String tag = cursor.getString(idxTag);
                String message = cursor.getString(idxMsg);
                logList.add(new LogEntry(id, timestamp, tag, message));
            }
            cursor.close();
        }
        return logList;
    }

    public synchronized void clearLogs() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE_LOGS, null, null);
    }
}
