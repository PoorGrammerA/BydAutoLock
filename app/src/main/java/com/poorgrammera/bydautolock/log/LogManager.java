package com.poorgrammera.bydautolock.log;

import android.content.Context;
import android.util.Log;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LogManager {
    private static Context appContext;
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();

    public static void init(Context context) {
        appContext = context.getApplicationContext();
    }

    public static void log(String tag, String message) {
        Log.d(tag, message);
        if (appContext != null) {
            executor.execute(() -> {
                try {
                    com.poorgrammera.bydautolock.storage.StorageManager sm = new com.poorgrammera.bydautolock.storage.StorageManager(appContext);
                    if (sm.isDebugLoggingEnabled()) {
                        LogDatabaseHelper.getInstance(appContext).insertLog(tag, message);
                    }
                } catch (Exception e) {
                    Log.e("LogManager", "Failed to write log to DB", e);
                }
            });
        }
    }
}
