package com.poorgrammera.bydautolock.geofence;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;

public class GeofenceManager {
    private static final String TAG = "GeofenceManager";
    public static final String GEOFENCE_ID = "vehicle_parking_geofence";
    private static final float GEOFENCE_RADIUS_METERS = 150.0f;

    private final Context context;
    private final GeofencingClient geofencingClient;
    private PendingIntent geofencePendingIntent;

    public GeofenceManager(Context context) {
        this.context = context.getApplicationContext();
        this.geofencingClient = LocationServices.getGeofencingClient(context);
    }

    @SuppressLint("MissingPermission")
    public com.google.android.gms.tasks.Task<Void> registerGeofence(double latitude, double longitude) {
        if (Math.abs(latitude) < 0.1 && Math.abs(longitude) < 0.1) {
            Log.w(TAG, "Cannot register geofence: invalid coordinates (" + latitude + ", " + longitude + ")");
            return com.google.android.gms.tasks.Tasks.forException(new IllegalArgumentException("Invalid coordinates"));
        }

        // Remove any existing geofence first to prevent duplicates
        removeGeofence();

        Geofence geofence = new Geofence.Builder()
                .setRequestId(GEOFENCE_ID)
                .setCircularRegion(latitude, longitude, GEOFENCE_RADIUS_METERS)
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER | Geofence.GEOFENCE_TRANSITION_EXIT)
                .setNotificationResponsiveness(5000) // 5 seconds maximum delay
                .build();

        GeofencingRequest request = new GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofence(geofence)
                .build();

        return geofencingClient.addGeofences(request, getGeofencePendingIntent());
    }

    public com.google.android.gms.tasks.Task<Void> removeGeofence() {
        return geofencingClient.removeGeofences(getGeofencePendingIntent());
    }

    private PendingIntent getGeofencePendingIntent() {
        if (geofencePendingIntent != null) {
            return geofencePendingIntent;
        }
        Intent intent = new Intent(context, GeofenceBroadcastReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }
        geofencePendingIntent = PendingIntent.getBroadcast(context, 0, intent, flags);
        return geofencePendingIntent;
    }
}
