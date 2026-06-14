package com.poorgrammera.bydautolock.geofence;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;
import com.poorgrammera.bydautolock.service.AutoLockForegroundService;

public class GeofenceBroadcastReceiver extends BroadcastReceiver {
    private static final String TAG = "GeofenceReceiver";

    public static final String ACTION_ENTER_GEOFENCE = "com.poorgrammera.bydautolock.action.ENTER_GEOFENCE";
    public static final String ACTION_EXIT_GEOFENCE = "com.poorgrammera.bydautolock.action.EXIT_GEOFENCE";

    @Override
    public void onReceive(Context context, Intent intent) {
        GeofencingEvent geofencingEvent = GeofencingEvent.fromIntent(intent);
        if (geofencingEvent == null) {
            Log.w(TAG, "Received null GeofencingEvent");
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Received null GeofencingEvent");
            return;
        }

        if (geofencingEvent.hasError()) {
            Log.e(TAG, "GeofencingEvent error code: " + geofencingEvent.getErrorCode());
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "GeofencingEvent error: " + geofencingEvent.getErrorCode());
            return;
        }

        int transition = geofencingEvent.getGeofenceTransition();
        Log.i(TAG, "Geofence transition received: " + transition);
        String transitionName = transition == com.google.android.gms.location.Geofence.GEOFENCE_TRANSITION_ENTER ? "ENTER" : "EXIT";
        com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Geofence transition received: " + transitionName);

        Intent serviceIntent = new Intent(context, AutoLockForegroundService.class);
        if (transition == com.google.android.gms.location.Geofence.GEOFENCE_TRANSITION_ENTER) {
            serviceIntent.setAction(ACTION_ENTER_GEOFENCE);
            startServiceHelper(context, serviceIntent);
        } else if (transition == com.google.android.gms.location.Geofence.GEOFENCE_TRANSITION_EXIT) {
            serviceIntent.setAction(ACTION_EXIT_GEOFENCE);
            startServiceHelper(context, serviceIntent);
        }
    }

    private void startServiceHelper(Context context, Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }
}
