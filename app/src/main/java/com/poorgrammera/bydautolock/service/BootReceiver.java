package com.poorgrammera.bydautolock.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;
import com.poorgrammera.bydautolock.storage.StorageManager;

public class BootReceiver extends BroadcastReceiver {

    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            StorageManager storageManager = new StorageManager(context);
            if (storageManager.isServiceEnabled() && storageManager.getDeviceMac() != null && !storageManager.getDeviceMac().isEmpty()) {
                Log.i(TAG, "Starting AutoLockForegroundService after boot completed.");
                Intent serviceIntent = new Intent(context, AutoLockForegroundService.class);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent);
                } else {
                    context.startService(serviceIntent);
                }
            }
        }
    }
}
