package com.poorgrammera.bydautolock.service;

import android.app.Notification;
import android.content.IntentFilter;
import com.poorgrammera.bydautolock.geofence.GeofenceManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.poorgrammera.bydautolock.MainActivity;
import com.poorgrammera.bydautolock.R;
import com.poorgrammera.bydautolock.bydapi.BydApiCallback;
import com.poorgrammera.bydautolock.bydapi.BydServiceHolder;
import com.poorgrammera.bydautolock.bydapi.BydVehicleService;
import com.poorgrammera.bydautolock.model.GpsInfo;
import com.poorgrammera.bydautolock.storage.StorageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

public class AutoLockForegroundService extends Service {

    private static final String TAG = "AutoLockService";
    private static final String CHANNEL_ID = "AutoLockServiceChannel";
    private static final int NOTIFICATION_ID = 8827;

    public static final String ACTION_NOTIF_UNLOCK = "com.poorgrammera.bydautolock.action.NOTIF_UNLOCK";
    public static final String ACTION_NOTIF_LOCK = "com.poorgrammera.bydautolock.action.NOTIF_LOCK";
    public static final String ACTION_NOTIF_DISABLE = "com.poorgrammera.bydautolock.action.NOTIF_DISABLE";

    public static class ServiceStateSnapshot {
        public final boolean isRunning;
        public final String targetDeviceName;
        public final String targetDeviceMac;
        public final Integer rawRssi;
        public final Double smoothedRssi;
        public final String proximityState; // "NEAR" or "FAR"
        public final long lastApiCallTime;
        public final String lastApiCallResult;
        public final String currentScanMode;
        public final String scanModeReason;

        public ServiceStateSnapshot() {
            this.isRunning = false;
            this.targetDeviceName = null;
            this.targetDeviceMac = null;
            this.rawRssi = null;
            this.smoothedRssi = null;
            this.proximityState = "FAR";
            this.lastApiCallTime = 0;
            this.lastApiCallResult = null;
            this.currentScanMode = "Stopped";
            this.scanModeReason = "Service not started";
        }

        public ServiceStateSnapshot(boolean isRunning, String targetDeviceName, String targetDeviceMac,
                                    Integer rawRssi, Double smoothedRssi, String proximityState,
                                    long lastApiCallTime, String lastApiCallResult) {
            this(isRunning, targetDeviceName, targetDeviceMac, rawRssi, smoothedRssi, proximityState,
                 lastApiCallTime, lastApiCallResult,
                 currentState != null ? currentState.currentScanMode : "Stopped",
                 currentState != null ? currentState.scanModeReason : "");
        }

        public ServiceStateSnapshot(boolean isRunning, String targetDeviceName, String targetDeviceMac,
                                    Integer rawRssi, Double smoothedRssi, String proximityState,
                                    long lastApiCallTime, String lastApiCallResult,
                                    String currentScanMode, String scanModeReason) {
            this.isRunning = isRunning;
            this.targetDeviceName = targetDeviceName;
            this.targetDeviceMac = targetDeviceMac;
            this.rawRssi = rawRssi;
            this.smoothedRssi = smoothedRssi;
            this.proximityState = proximityState;
            this.lastApiCallTime = lastApiCallTime;
            this.lastApiCallResult = lastApiCallResult;
            this.currentScanMode = currentScanMode != null ? currentScanMode : "Stopped";
            this.scanModeReason = scanModeReason != null ? scanModeReason : "";
        }

        public ServiceStateSnapshot copyWith(Boolean isRunning, String targetDeviceName, String targetDeviceMac,
                                             Integer rawRssi, Double smoothedRssi, String proximityState,
                                             Long lastApiCallTime, String lastApiCallResult) {
            return copyWith(isRunning, targetDeviceName, targetDeviceMac, rawRssi, smoothedRssi, proximityState,
                            lastApiCallTime, lastApiCallResult, null, null);
        }

        public ServiceStateSnapshot copyWith(Boolean isRunning, String targetDeviceName, String targetDeviceMac,
                                             Integer rawRssi, Double smoothedRssi, String proximityState,
                                             Long lastApiCallTime, String lastApiCallResult,
                                             String currentScanMode, String scanModeReason) {
            return new ServiceStateSnapshot(
                isRunning != null ? isRunning : this.isRunning,
                targetDeviceName != null ? targetDeviceName : this.targetDeviceName,
                targetDeviceMac != null ? targetDeviceMac : this.targetDeviceMac,
                rawRssi != null ? rawRssi : this.rawRssi,
                smoothedRssi != null ? smoothedRssi : this.smoothedRssi,
                proximityState != null ? proximityState : this.proximityState,
                lastApiCallTime != null ? lastApiCallTime : this.lastApiCallTime,
                lastApiCallResult != null ? lastApiCallResult : this.lastApiCallResult,
                currentScanMode != null ? currentScanMode : this.currentScanMode,
                scanModeReason != null ? scanModeReason : this.scanModeReason
            );
        }
    }

    public interface StateListener {
        void onStateUpdated(ServiceStateSnapshot state);
    }

    private static ServiceStateSnapshot currentState = new ServiceStateSnapshot();
    private static final List<StateListener> listeners = new CopyOnWriteArrayList<>();

    public static synchronized void registerListener(StateListener listener) {
        listeners.add(listener);
        listener.onStateUpdated(currentState);
    }

    public static synchronized void unregisterListener(StateListener listener) {
        listeners.remove(listener);
    }

    public static ServiceStateSnapshot getCurrentState() {
        return currentState;
    }

    private static synchronized void updateState(StateUpdater updater) {
        currentState = updater.update(currentState);
        for (StateListener listener : listeners) {
            try {
                listener.onStateUpdated(currentState);
            } catch (Exception e) {
                Log.e(TAG, "Error notifying state listener", e);
            }
        }
    }

    private interface StateUpdater {
        ServiceStateSnapshot update(ServiceStateSnapshot oldState);
    }

    // Regression outlier filtering fields
    private static class RssiPoint {
        long timeMs;
        int dbm;

        RssiPoint(long timeMs, int dbm) {
            this.timeMs = timeMs;
            this.dbm = dbm;
        }
    }

    private final List<RssiPoint> rssiWindow = new ArrayList<>();
    private int consecutiveRejections = 0;

    // Signal loss grace period fields
    private boolean isSignalLossGraceActive = false;
    private final Handler signalLossGraceHandler = new Handler();
    private final Runnable signalLossGraceRunnable = new Runnable() {
        @Override
        public void run() {
            synchronized (AutoLockForegroundService.this) {
                if (isSignalLossGraceActive && "NEAR".equals(currentProximityState)) {
                    Log.w(TAG, "BLE signal loss grace period expired. Triggering fallback safety lock.");
                    com.poorgrammera.bydautolock.log.LogManager.log(TAG, "BLE signal loss grace expired. Triggering fallback safety lock.");
                    isSignalLossGraceActive = false;
                    currentProximityState = "FAR";
                    updateState(old -> old.copyWith(null, null, null, null, null, "FAR", null, null));
                    updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: Signal Lost (Safety Lock)");
                    triggerCarAction(false, true);
                }
            }
        }
    };
    private static final long SIGNAL_LOSS_GRACE_PERIOD_MS = 120000L; // 2 minutes

    private StorageManager storageManager;
    private BluetoothAdapter bluetoothAdapter;
    private String targetMac;
    private String targetName;

    private Double smoothedRssi = null;
    private String currentProximityState = "FAR"; // "NEAR" or "FAR"

    // RSSI logging aggregation variables
    private long lastRssiLogTime = 0L;
    private int rssiSum = 0;
    private int rssiCount = 0;
    private int rssiMin = Integer.MAX_VALUE;
    private int rssiMax = Integer.MIN_VALUE;
    private double filteredRssiSum = 0.0;
    private Float lastCalculatedDistance = null;
    private long lastNotificationUpdateMs = 0;
    private static final long NOTIFICATION_THROTTLE_MS = 2000;

    private final Handler gpsPollHandler = new Handler();
    private long currentGpsPollIntervalMs = 5 * 60 * 1000L;
    private long lastFetchedGpsTimestamp = 0;

    private final Handler watchdogHandler = new Handler();
    private static final long WATCHDOG_INTERVAL_MS = 5 * 60 * 1000L; // 5 minutes
    private final Runnable watchdogRunnable = new Runnable() {
        @Override
        public void run() {
            boolean geofenceEnabled = storageManager.isGeofencingEnabled();
            boolean shouldBeScanning = false;
            if (!isStationary) {
                if (!geofenceEnabled) {
                    shouldBeScanning = true;
                } else if (isInsideGeofence) {
                    shouldBeScanning = true;
                }
            }

            if (shouldBeScanning && smoothedRssi == null) {
                Log.i(TAG, "Watchdog: refreshing BLE scan to ensure reliability.");
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Watchdog: refreshing BLE scan.");
                adjustScanModeDynamically(true);
            }
            watchdogHandler.postDelayed(this, WATCHDOG_INTERVAL_MS);
        }
    };

    private final Handler sessionRefreshHandler = new Handler();
    private static final long SESSION_REFRESH_INTERVAL_MS = 15 * 60 * 1000L; // 15 minutes

    private final Runnable sessionRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            refreshSessionBackground();
            sessionRefreshHandler.postDelayed(this, SESSION_REFRESH_INTERVAL_MS);
        }
    };

    private boolean isDrivingModeActive = false;
    private int unchangedGpsCount = 0;
    private final Handler drivingModeHandler = new Handler();
    private final Runnable drivingModeTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            if (isDrivingModeActive && smoothedRssi == null) {
                Log.i(TAG, "Driving mode timeout. Restoring geofence.");
                isDrivingModeActive = false;
                restoreGeofenceAfterDrive();
            }
        }
    };

    private final Runnable gpsPollRunnable = new Runnable() {
        @Override
        public void run() {
            pollVehicleGpsBackground();
        }
    };

    private final android.content.BroadcastReceiver serviceReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                if (state == BluetoothAdapter.STATE_OFF) {
                    Log.w(TAG, "Bluetooth turned off. Pausing BLE scanning.");
                    stopScanning();
                    smoothedRssi = null;
                    updateState(old -> new ServiceStateSnapshot(
                        old.isRunning,
                        old.targetDeviceName,
                        old.targetDeviceMac,
                        null,
                        null,
                        old.proximityState,
                        old.lastApiCallTime,
                        "Bluetooth Disabled"
                    ));
                    updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: Bluetooth Disabled");
                } else if (state == BluetoothAdapter.STATE_ON) {
                    Log.i(TAG, "Bluetooth turned on. Resuming geofencing.");
                    initializeGeofencing();
                }
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                Log.d(TAG, "Screen turned on. Refreshing BLE scan if active.");
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Screen ON: refreshing BLE scan.");
                boolean geofenceEnabled = storageManager.isGeofencingEnabled();
                boolean shouldBeScanning = false;
                if (!isStationary) {
                    if (!geofenceEnabled) {
                        shouldBeScanning = true;
                    } else if (isInsideGeofence) {
                        shouldBeScanning = true;
                    }
                }
                if (shouldBeScanning && smoothedRssi == null) {
                    adjustScanModeDynamically(true);
                }
            } else if (ACTION_NOTIF_UNLOCK.equals(action)) {
                Log.i(TAG, "Notification Action: Unlock triggered.");
                triggerCarAction(true, false);
            } else if (ACTION_NOTIF_LOCK.equals(action)) {
                Log.i(TAG, "Notification Action: Lock triggered.");
                triggerCarAction(false, false);
            } else if (ACTION_NOTIF_DISABLE.equals(action)) {
                Log.i(TAG, "Notification Action: Disable triggered.");
                storageManager.setServiceEnabled(false);
                stopSelf();
            }
        }
    };

    private GeofenceManager geofenceManager;
    private boolean usePlayServicesGeofencing = false;

    private android.hardware.SensorManager sensorManager;
    private android.hardware.Sensor motionSensor;
    private boolean isMotionSensorRegistered = false;
    private boolean isStationary = false;
    private final Handler motionSleepHandler = new Handler();
    private static final long STATIONARY_TIMEOUT_MS = 5 * 60 * 1000L; // 5 minutes

    private final Runnable motionSleepRunnable = new Runnable() {
        @Override
        public void run() {
            boolean isAllowedToSleep = !storageManager.isGeofencingEnabled() || isInsideGeofence;
            if (isAllowedToSleep && smoothedRssi == null && !isStationary) {
                Log.i(TAG, "Device has been stationary for 5 minutes. Pausing BLE scanning.");
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Device stationary 5 min. Pausing BLE scanning to save battery.");
                isStationary = true;
                registerSignificantMotionSensor();
                adjustScanModeDynamically(false);
            }
        }
    };

    private final android.hardware.TriggerEventListener motionTriggerListener = new android.hardware.TriggerEventListener() {
        @Override
        public void onTrigger(android.hardware.TriggerEvent event) {
            Log.i(TAG, "Significant motion detected. Resuming BLE scanning.");
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Significant motion detected. Resuming BLE scanning.");
            isStationary = false;
            isMotionSensorRegistered = false;
            boolean geofenceEnabled = storageManager.isGeofencingEnabled();
            if (!geofenceEnabled || isInsideGeofence) {
                adjustScanModeDynamically(true);
                resetMotionSleepTimer();
            }
        }
    };

    private final Handler dutyCycleHandler = new Handler();
    private boolean isDutyCycleScanning = false;
    private boolean isDutyCycleEnabled = false;

    private final Runnable dutyCycleRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isInsideGeofence || smoothedRssi != null || isStationary) {
                isDutyCycleEnabled = false;
                return;
            }

            if (isDutyCycleScanning) {
                Log.d(TAG, "Duty cycle: Pausing BLE scan for 10 seconds.");
                stopScanning();
                isDutyCycleScanning = false;
                String reasonStr = "Inside geofence: disconnected" + (lastCalculatedDistance != null ? String.format(java.util.Locale.US, " (distance: %.1fm)", lastCalculatedDistance) : "");
                updateState(old -> old.copyWith(null, null, null, null, null, null, null, null, "Paused (Duty Cycle)", reasonStr));
                dutyCycleHandler.postDelayed(this, 10000L); // 10 seconds pause
            } else {
                Log.d(TAG, "Duty cycle: Starting BLE scan for 10 seconds.");
                startScanning(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY, false);
                isDutyCycleScanning = true;
                String reasonStr = "Inside geofence: disconnected" + (lastCalculatedDistance != null ? String.format(java.util.Locale.US, " (distance: %.1fm)", lastCalculatedDistance) : "");
                updateState(old -> old.copyWith(null, null, null, null, null, null, null, null, "Scanning (Duty Cycle)", reasonStr));
                dutyCycleHandler.postDelayed(this, 10000L); // 10 seconds scan
            }
        }
    };

    private final Handler bleTimeoutHandler = new Handler();
    private boolean isInsideGeofence = false;
    private boolean isLocationListening = false;
    private boolean isGeofenceAccelActive = false;
    private final Handler geofenceAccelHandler = new Handler();

    private final Runnable geofenceAccelRunnable = new Runnable() {
        @Override
        public void run() {
            if (isGeofenceAccelActive) {
                Log.i(TAG, "Geofence acceleration scan finished. Switching to duty cycle.");
                isGeofenceAccelActive = false;
                adjustScanModeDynamically(false);
            }
        }
    };

    private final Runnable bleTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            Log.w(TAG, "BLE scan timeout (10 seconds without advertisement).");
            onBleSignalLost();
        }
    };

    private final android.location.LocationListener locationListener = new android.location.LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            if (location != null) {
                checkGeofenceTransition(location);
            }
        }
        @Override
        public void onStatusChanged(String provider, int status, android.os.Bundle extras) {}
        @Override
        public void onProviderEnabled(String provider) {}
        @Override
        public void onProviderDisabled(String provider) {}
    };

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            resetBleTimeout();
            int rssi = result.getRssi();
            processRssi(rssi);
        }

        @Override
        public void onScanFailed(int errorCode) {
            Log.e(TAG, "BLE Scan failed with error code: " + errorCode);
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "BLE Scan failed: " + errorCode);
            synchronized (AutoLockForegroundService.this) {
                isScanning = false;
                currentScanMode = -1;
            }
            updateState(old -> old.copyWith(null, null, null, null, null, null, null, "Scan failed (" + errorCode + ")"));
            
            // Retry scan after 10 seconds to recover
            watchdogHandler.postDelayed(() -> {
                Log.i(TAG, "Retrying BLE scan after failure...");
                adjustScanModeDynamically(true);
            }, 10000L);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        storageManager = new StorageManager(this);

        BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (bluetoothManager != null) {
            bluetoothAdapter = bluetoothManager.getAdapter();
        }

        geofenceManager = new GeofenceManager(this);
        sensorManager = (android.hardware.SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            motionSensor = sensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_SIGNIFICANT_MOTION);
        }

        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(ACTION_NOTIF_UNLOCK);
        filter.addAction(ACTION_NOTIF_LOCK);
        filter.addAction(ACTION_NOTIF_DISABLE);
        androidx.core.content.ContextCompat.registerReceiver(this, serviceReceiver, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED);

        // Set session updates listener to save token changes locally
        BydVehicleService service = BydServiceHolder.getInstance();
        if (service != null) {
            service.setSessionListener(new BydVehicleService.SessionListener() {
                @Override
                public void onSessionUpdated(String userId, String signToken, String encryToken) {
                    storageManager.setUserId(userId);
                    storageManager.setSignToken(signToken);
                    storageManager.setEncryToken(encryToken);
                    Log.d(TAG, "Silent re-login session updated in background service.");
                }

                @Override
                public void onSessionExpired() {
                    Log.e(TAG, "BYD session expired. User needs to re-authenticate.");
                    updateState(old -> old.copyWith(null, null, null, null, null, null, null, "Session expired, login required"));
                }
            });
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification("Initializing...", "Waiting for signal..."));

        targetMac = storageManager.getDeviceMac();
        targetName = storageManager.getDeviceName();

        com.poorgrammera.bydautolock.log.LogManager.log(TAG, "onStartCommand: Target device: " + targetName + " (" + targetMac + ")");

        if (targetMac == null || targetMac.isEmpty()) {
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "onStartCommand: Target MAC is empty. Stopping service.");
            stopSelf();
            return START_NOT_STICKY;
        }

        updateState(old -> old.copyWith(
            true,
            targetName,
            targetMac,
            null,
            null,
            currentProximityState,
            null,
            null
        ));

        updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Service Active (" + currentProximityState + ")");
        
        if (geofenceManager == null) {
            geofenceManager = new GeofenceManager(this);
        }

        if (intent != null) {
            String action = intent.getAction();
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "onStartCommand received action: " + action);
            if ("com.poorgrammera.bydautolock.action.ENTER_GEOFENCE".equals(action)) {
                Log.i(TAG, "onStartCommand: ENTER_GEOFENCE action received.");
                enterGeofence();
                return START_STICKY;
            } else if ("com.poorgrammera.bydautolock.action.EXIT_GEOFENCE".equals(action)) {
                Log.i(TAG, "onStartCommand: EXIT_GEOFENCE action received.");
                exitGeofence();
                return START_STICKY;
            }
        } else {
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "onStartCommand started with null intent (re-created by OS)");
        }

        initializeGeofencing();

        gpsPollHandler.removeCallbacks(gpsPollRunnable);
        currentGpsPollIntervalMs = 5 * 60 * 1000L;
        gpsPollHandler.post(gpsPollRunnable);

        sessionRefreshHandler.removeCallbacks(sessionRefreshRunnable);
        sessionRefreshHandler.postDelayed(sessionRefreshRunnable, SESSION_REFRESH_INTERVAL_MS);

        watchdogHandler.removeCallbacks(watchdogRunnable);
        watchdogHandler.postDelayed(watchdogRunnable, WATCHDOG_INTERVAL_MS);
        
        return START_STICKY;
    }

    private int currentScanMode = -1; // -1 means stopped, otherwise ScanSettings.SCAN_MODE_...
    private boolean isScanning = false;

    private synchronized void startScanning(int androidScanMode, boolean force) {
        if (bluetoothAdapter == null) {
            Log.e(TAG, "BluetoothAdapter is null.");
            return;
        }
        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
        if (scanner == null) {
            Log.e(TAG, "BluetoothLeScanner is not available.");
            return;
        }

        if (isScanning) {
            if (!force && currentScanMode == androidScanMode) {
                // Already scanning in this mode
                return;
            }
            // Stop scanning first to change mode or force restart
            stopScanning();
        }

        ScanFilter filter = new ScanFilter.Builder().setDeviceAddress(targetMac).build();
        List<ScanFilter> filters = Collections.singletonList(filter);

        ScanSettings settings = new ScanSettings.Builder()
            .setScanMode(androidScanMode)
            .setReportDelay(0)
            .build();

        try {
            scanner.startScan(filters, settings, scanCallback);
            isScanning = true;
            currentScanMode = androidScanMode;
            Log.d(TAG, "Started BLE scan in mode: " + getScanModeName(androidScanMode) + " for " + targetName + " (" + targetMac + ")");
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Started BLE scan in mode: " + getScanModeName(androidScanMode));
        } catch (Exception e) {
            Log.e(TAG, "Failed to start BLE scan: " + e.getMessage(), e);
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "BLE Scan Error: " + e.getMessage());
        }
    }

    private synchronized void stopScanning() {
        if (bluetoothAdapter != null && bluetoothAdapter.getBluetoothLeScanner() != null && isScanning) {
            try {
                bluetoothAdapter.getBluetoothLeScanner().stopScan(scanCallback);
                isScanning = false;
                currentScanMode = -1;
                Log.d(TAG, "Stopped background BLE scan.");
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Stopped BLE scan.");
            } catch (Exception e) {
                Log.e(TAG, "Error stopping scan: " + e.getMessage(), e);
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "BLE Stop Scan Error: " + e.getMessage());
            }
        }
    }

    private String getScanModeName(int mode) {
        switch (mode) {
            case android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY: return "Low Latency";
            case android.bluetooth.le.ScanSettings.SCAN_MODE_BALANCED: return "Balanced";
            case android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_POWER: return "Low Power";
            default: return "Unknown (" + mode + ")";
        }
    }

    private Integer computeRegressionPrediction() {
        List<RssiPoint> points;
        synchronized (rssiWindow) {
            if (rssiWindow.size() < 3) {
                return null;
            }
            int size = rssiWindow.size();
            int fromIndex = Math.max(0, size - 12);
            points = new ArrayList<>(rssiWindow.subList(fromIndex, size));
        }

        double firstTime = points.get(0).timeMs;
        double currentTimeOffset = System.currentTimeMillis() - firstTime;
        int n = points.size();

        double sumX = 0.0;
        double sumY = 0.0;
        double sumXY = 0.0;
        double sumX2 = 0.0;

        for (RssiPoint p : points) {
            double x = p.timeMs - firstTime;
            double y = p.dbm;
            sumX += x;
            sumY += y;
            sumXY += y * x;
            sumX2 += x * x;
        }

        double denominator = (sumX2 * n) - (sumX * sumX);
        if (Math.abs(denominator) < 1e-9) {
            return points.get(points.size() - 1).dbm;
        }

        double slope = ((sumXY * n) - (sumX * sumY)) / denominator;
        double intercept = (sumY - (sumX * slope)) / n;

        double prediction = (slope * currentTimeOffset) + intercept;
        int predictedRssi = (int) Math.round(prediction);

        if (predictedRssi < -120) predictedRssi = -120;
        if (predictedRssi > 0) predictedRssi = 0;

        return predictedRssi;
    }

    private synchronized void cancelSignalLossGracePeriod() {
        if (isSignalLossGraceActive) {
            Log.i(TAG, "BLE signal recovered. Cancelling loss grace period.");
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "BLE signal recovered. Grace period cancelled.");
            isSignalLossGraceActive = false;
            signalLossGraceHandler.removeCallbacks(signalLossGraceRunnable);
            if ("NEAR".equals(currentProximityState)) {
                updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: NEAR (Active)");
            }
        }
    }

    private void processRssi(int rawRssi) {
        if (!isDrivingModeActive) {
            Log.i(TAG, "BLE signal caught. Pausing geofence and activating driving mode.");
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "BLE signal caught (RSSI: " + rawRssi + "). Activating driving mode.");
            isDrivingModeActive = true;
            unchangedGpsCount = 0;
            drivingModeHandler.removeCallbacks(drivingModeTimeoutRunnable);
            
            if (geofenceManager != null) {
                geofenceManager.removeGeofence();
            }
            stopListeningLocation();
            
            currentGpsPollIntervalMs = 60 * 1000L;
            scheduleNextGpsPoll(0);
        } else {
            drivingModeHandler.removeCallbacks(drivingModeTimeoutRunnable);
        }

        if (isStationary) {
            isStationary = false;
            unregisterSignificantMotionSensor();
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Device is active. Stopped stationary sleep mode.");
        }
        motionSleepHandler.removeCallbacks(motionSleepRunnable);

        cancelSignalLossGracePeriod();

        long now = System.currentTimeMillis();
        float alpha = storageManager.getRssiAlpha();
        double targetAlpha = alpha;

        synchronized (rssiWindow) {
            rssiWindow.add(new RssiPoint(now, rawRssi));
            while (rssiWindow.size() > 13) {
                rssiWindow.remove(0);
            }
            
            Integer predicted = computeRegressionPrediction();
            if (predicted != null && Math.abs(rawRssi - predicted) > 8) {
                consecutiveRejections++;
                Log.d(TAG, "RSSI outlier rejected: actual=" + rawRssi + " predicted=" + predicted + " consecutive=" + consecutiveRejections);
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "RSSI outlier rejected: raw=" + rawRssi + " predicted=" + predicted + " consecutive=" + consecutiveRejections);
                
                if (consecutiveRejections >= 3) {
                    Log.w(TAG, "3 consecutive rejections, resetting window and forcing raw value.");
                    consecutiveRejections = 0;
                    rssiWindow.clear();
                } else {
                    double tempAlpha = consecutiveRejections * 0.024;
                    if (tempAlpha < 0.02) tempAlpha = 0.02;
                    if (tempAlpha > alpha) tempAlpha = alpha;
                    targetAlpha = tempAlpha;
                }
            } else {
                consecutiveRejections = 0;
            }
        }

        double newEma;
        if (smoothedRssi == null) {
            newEma = rawRssi;
        } else {
            newEma = rawRssi * targetAlpha + smoothedRssi * (1.0 - targetAlpha);
        }
        smoothedRssi = newEma;

        // System Log for real-time debugging (Logcat only)
        Log.d(TAG, "RSSI raw: " + rawRssi + " | Filtered: " + String.format(Locale.getDefault(), "%.1f", newEma));

        // Aggregate RSSI logging to prevent DB spam
        long nowMs = System.currentTimeMillis();
        if (lastRssiLogTime == 0L) {
            lastRssiLogTime = nowMs;
        }
        rssiSum += rawRssi;
        rssiCount++;
        if (rawRssi < rssiMin) rssiMin = rawRssi;
        if (rawRssi > rssiMax) rssiMax = rawRssi;
        filteredRssiSum += newEma;

        if (nowMs - lastRssiLogTime >= 10000L) { // 10 seconds grouping
            flushRssiSummaryLog();
        }

        updateState(old -> old.copyWith(
            null,
            null,
            null,
            rawRssi,
            newEma,
            null,
            null,
            null
        ));

        checkStateTransitions(newEma);

        boolean geofenceEnabled = storageManager.isGeofencingEnabled();
        if ((geofenceEnabled && isInsideGeofence) || !geofenceEnabled) {
            adjustScanModeDynamically(false);
        }
    }

    private void flushRssiSummaryLog() {
        if (rssiCount == 0) return;
        long duration = System.currentTimeMillis() - lastRssiLogTime;
        double avgRaw = (double) rssiSum / rssiCount;
        double avgFiltered = filteredRssiSum / rssiCount;
        String msg = String.format(Locale.getDefault(), 
            "RSSI raw: %d~%d (avg: %.1f) | Filtered avg: %.1f [%.1fs, %dpkts]",
            rssiMin, rssiMax, avgRaw, avgFiltered, duration / 1000.0, rssiCount);
        com.poorgrammera.bydautolock.log.LogManager.log(TAG, msg);
        
        // Reset accumulator
        rssiSum = 0;
        rssiCount = 0;
        rssiMin = Integer.MAX_VALUE;
        rssiMax = Integer.MIN_VALUE;
        filteredRssiSum = 0.0;
        lastRssiLogTime = System.currentTimeMillis();
    }

    private void checkStateTransitions(double rssi) {
        double unlockThresh = storageManager.getUnlockRssi();
        double lockThresh = storageManager.getLockRssi();

        if ("FAR".equals(currentProximityState)) {
            // Hysteresis check: RSSI must be equal to or stronger than unlockThreshold to trigger unlock
            if (rssi >= unlockThresh) {
                flushRssiSummaryLog();
                currentProximityState = "NEAR";
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Proximity transition: FAR -> NEAR (RSSI: " + String.format(Locale.getDefault(), "%.1f", rssi) + " >= threshold: " + unlockThresh + ")");
                updateState(old -> old.copyWith(null, null, null, null, null, "NEAR", null, null));
                updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: NEAR (Triggers Unlock)");
                triggerCarAction(true, true);
            }
        } else {
            // Hysteresis check: RSSI must be equal to or weaker than lockThreshold to trigger lock
            if (rssi <= lockThresh) {
                flushRssiSummaryLog();
                currentProximityState = "FAR";
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Proximity transition: NEAR -> FAR (RSSI: " + String.format(Locale.getDefault(), "%.1f", rssi) + " <= threshold: " + lockThresh + ")");
                updateState(old -> old.copyWith(null, null, null, null, null, "FAR", null, null));
                updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: FAR (Triggers Lock)");
                triggerCarAction(false, true);
            }
        }
    }

    private void triggerCarAction(boolean unlock, boolean isProximityTrigger) {
        if (isProximityTrigger) {
            if (unlock && !storageManager.isAutoUnlockOnApproach()) {
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Skipping auto unlock on approach: Disabled by settings.");
                return;
            }
            if (!unlock && !storageManager.isAutoLockOnDeparture()) {
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Skipping auto lock on departure: Disabled by settings.");
                return;
            }
        }

        final String selectedVin = storageManager.getSelectedVin();
        String tempVin = selectedVin;
        if (tempVin == null || tempVin.isEmpty()) {
            String vins = storageManager.getVins();
            if (vins != null && !vins.isEmpty()) {
                tempVin = vins.split(",")[0];
            }
        }
        final String finalVin = tempVin;
        final BydVehicleService service = BydServiceHolder.getInstance();

        if (finalVin != null && !finalVin.isEmpty() && service != null) {
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Checking vehicle driving state before " + (unlock ? "unlock" : "lock") + "...");
            service.fetchVehicleStatus(finalVin, new BydApiCallback<>() {
                @Override
                public void onSuccess(com.poorgrammera.bydautolock.model.VehicleStatus status) {
                    if (status.isDrivingState()) {
                        com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Proximity action aborted: Vehicle is driving or in a drive-ready state (Power=" + status.getPowerGear() + ", EPB=" + status.getEpb() + ", Speed=" + status.getSpeed() + ")");
                        updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: Action aborted (Driving Mode)");
                        return;
                    }
                    triggerCarActionWithRetry(unlock, 1, true);
                }

                @Override
                public void onError(String msg, Exception e) {
                    com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Failed to check driving state (" + msg + "). Proceeding with action...");
                    triggerCarActionWithRetry(unlock, 1, true);
                }
            });
        } else {
            triggerCarActionWithRetry(unlock, 1, true);
        }
    }

    private void triggerCarActionWithRetry(final boolean unlock, final int attempt, final boolean needReLogin) {
        final String selectedVin = storageManager.getSelectedVin();
        String tempVin = selectedVin;
        if (tempVin == null || tempVin.isEmpty()) {
            String vins = storageManager.getVins();
            if (vins != null && !vins.isEmpty()) {
                tempVin = vins.split(",")[0];
            }
        }
        final String finalVin = tempVin;
        final String pin = storageManager.getPin();

        if (finalVin == null || finalVin.isEmpty() || pin == null || pin.isEmpty()) {
            Log.e(TAG, "Cannot trigger API: VIN or PIN is empty.");
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API error: VIN or PIN is empty.");
            updateState(old -> old.copyWith(null, null, null, null, null, null, null, "Error: Missing VIN/PIN"));
            return;
        }

        final BydVehicleService service = BydServiceHolder.getInstance();
        if (service == null) {
            Log.e(TAG, "Cannot trigger API: BydVehicleService is null.");
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API error: BydVehicleService is null.");
            updateState(old -> old.copyWith(null, null, null, null, null, null, null, "Error: Service not initialized"));
            return;
        }

        final String actionText = unlock ? "UNLOCKING" : "LOCKING";
        Log.i(TAG, "Proximity triggered action: " + actionText + " car (attempt: " + attempt + ", VIN: " + finalVin + ")");
        com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API trigger: " + actionText + " (attempt " + attempt + "/3)");
        
        long callTime = System.currentTimeMillis();
        updateState(old -> old.copyWith(null, null, null, null, null, null, callTime, 
            String.format(Locale.getDefault(), "Triggering %s (attempt %d/3)...", actionText, attempt)));
        updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), 
            String.format(Locale.getDefault(), "Status: %s (attempt %d/3)...", actionText, attempt));

        BydApiCallback<Boolean> callback = new BydApiCallback<>() {
            @Override
            public void onSuccess(Boolean result) {
                if (result) {
                    String outcome = actionText + " Success";
                    Log.i(TAG, "Car " + actionText + " execution outcome: " + outcome);
                    com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API Success: " + actionText);
                    updateState(old -> old.copyWith(null, null, null, null, null, null, System.currentTimeMillis(), outcome));
                    updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: " + outcome);
                    
                    // Vibrate on success: 1 for unlock, 2 for lock
                    vibrate(unlock ? 1 : 2);

                    // If unlock was successful and autoAcOnUnlock is checked, turn on AC
                    if (unlock && storageManager.isAutoAcOnUnlock()) {
                        triggerAcOn(finalVin, pin);
                    }
                    // If lock was successful and autoAcOffOnLock is checked, turn off AC
                    if (!unlock) {
                        recordLocationOnLock(finalVin);
                        if (storageManager.isAutoAcOffOnLock()) {
                            triggerAcOff(finalVin, pin);
                        }
                    }
                } else {
                    handleFailure(new Exception("API returned false (pending or unknown failure)"));
                }
            }

            @Override
            public void onError(String msg, Exception e) {
                handleFailure(new Exception(msg != null ? msg : "Unknown error", e));
            }

            private void handleFailure(Exception reason) {
                Log.w(TAG, actionText + " attempt " + attempt + " failed: " + reason.getMessage());
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API Attempt " + attempt + " failed: " + reason.getMessage());
                
                if (attempt < 3) {
                    long delayMs = 3000;
                    Log.i(TAG, "Scheduling retry " + (attempt + 1) + "/3 in " + (delayMs/1000) + "s...");
                    com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API Retry " + (attempt + 1) + " scheduled in 3s");
                    new Thread(() -> {
                        try {
                            Thread.sleep(delayMs);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                        }
                        triggerCarActionWithRetry(unlock, attempt + 1, needReLogin);
                    }).start();
                } else if (needReLogin) {
                    Log.w(TAG, "3 attempts failed. Performing silent re-login to renew session token...");
                    com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API 3 attempts failed. Starting silent re-login...");
                    updateState(old -> old.copyWith(null, null, null, null, null, null, System.currentTimeMillis(), "Renewing session..."));
                    updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: Renewing session...");
                    
                    String username = storageManager.getUsername();
                    String password = storageManager.getPassword();
                    if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
                        Log.e(TAG, "Silent re-login skipped: credentials missing.");
                        com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API Re-login skipped: credentials missing.");
                        finalizeError("Login credentials missing");
                        return;
                    }

                    service.login(username, password, new BydApiCallback<String>() {
                        @Override
                        public void onSuccess(String userId) {
                            Log.i(TAG, "Silent re-login succeeded! Retrying action one last time.");
                            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API Silent re-login succeeded. Retrying command.");
                            triggerCarActionWithRetry(unlock, 1, false);
                        }

                        @Override
                        public void onError(String msg, Exception e) {
                            Log.e(TAG, "Silent re-login failed: " + msg, e);
                            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API Silent re-login failed: " + msg);
                            finalizeError("Re-login failed: " + msg);
                        }
                    });
                } else {
                    finalizeError(reason.getMessage());
                }
            }

            private void finalizeError(String details) {
                String errorMsg = actionText + " Error: " + details;
                Log.e(TAG, "Final execution failure: " + errorMsg);
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "API Final Error: " + errorMsg);
                updateState(old -> old.copyWith(null, null, null, null, null, null, System.currentTimeMillis(), errorMsg));
                updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: " + errorMsg);
            }
        };

        if (unlock) {
            service.unlock(finalVin, pin, callback);
        } else {
            service.lock(finalVin, pin, callback);
        }
    }

    private void triggerAcOn(String vin, String pin) {
        double temp = storageManager.getAcTargetTemp();
        int windLevelVal = storageManager.getAcWindLevel();
        Integer windLevel = windLevelVal > 0 ? windLevelVal : null;
        int cycleMode = storageManager.getAcCycleMode();
        Log.i(TAG, "Proximity auto-AC: Starting climate control to " + temp + "°C, wind level: " + windLevelVal + ", cycle mode: " + cycleMode);
        
        BydVehicleService service = BydServiceHolder.getInstance();
        if (service != null) {
            service.startClimate(vin, temp, storageManager.getAcDuration(), cycleMode, windLevel, pin, new BydApiCallback<>() {
                @Override
                public void onSuccess(Boolean result) {
                    Log.i(TAG, "Proximity auto-AC outcome: Success");
                }

                @Override
                public void onError(String msg, Exception e) {
                    Log.e(TAG, "Proximity auto-AC failed: " + msg, e);
                }
            });
        }
    }

    private void triggerAcOff(String vin, String pin) {
        Log.i(TAG, "Proximity auto-AC: Stopping climate control");
        
        BydVehicleService service = BydServiceHolder.getInstance();
        if (service != null) {
            service.stopClimate(vin, pin, new BydApiCallback<>() {
                @Override
                public void onSuccess(Boolean result) {
                    Log.i(TAG, "Proximity auto-AC stop outcome: Success");
                }

                @Override
                public void onError(String msg, Exception e) {
                    Log.e(TAG, "Proximity auto-AC stop failed: " + msg, e);
                }
            });
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            String name = "BYD Proximity Lock Service";
            String descriptionText = "Monitors Bluetooth RSSI to lock/unlock vehicle automatically";
            int importance = NotificationManager.IMPORTANCE_LOW;
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, name, importance);
            channel.setDescription(descriptionText);
            NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification(String title, String text) {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, flags);

        Intent unlockIntent = new Intent(ACTION_NOTIF_UNLOCK);
        PendingIntent unlockPendingIntent = PendingIntent.getBroadcast(this, 1, unlockIntent, PendingIntent.FLAG_IMMUTABLE);

        Intent lockIntent = new Intent(ACTION_NOTIF_LOCK);
        PendingIntent lockPendingIntent = PendingIntent.getBroadcast(this, 2, lockIntent, PendingIntent.FLAG_IMMUTABLE);

        Intent disableIntent = new Intent(ACTION_NOTIF_DISABLE);
        PendingIntent disablePendingIntent = PendingIntent.getBroadcast(this, 3, disableIntent, PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.mipmap.ic_launcher, getString(R.string.notif_action_unlock), unlockPendingIntent)
            .addAction(R.mipmap.ic_launcher, getString(R.string.notif_action_lock), lockPendingIntent)
            .addAction(R.mipmap.ic_launcher, getString(R.string.notif_action_stop), disablePendingIntent)
            .build();
    }

    private void updateNotification(String title, String text) {
        NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(title, text));
        }
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(serviceReceiver);
        gpsPollHandler.removeCallbacks(gpsPollRunnable);
        sessionRefreshHandler.removeCallbacks(sessionRefreshRunnable);
        bleTimeoutHandler.removeCallbacks(bleTimeoutRunnable);
        motionSleepHandler.removeCallbacks(motionSleepRunnable);
        dutyCycleHandler.removeCallbacks(dutyCycleRunnable);
        watchdogHandler.removeCallbacks(watchdogRunnable);
        signalLossGraceHandler.removeCallbacks(signalLossGraceRunnable);
        unregisterSignificantMotionSensor();
        stopListeningLocation();
        stopScanning();
        updateState(old -> old.copyWith(
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            "Stopped"
        ));
        super.onDestroy();
        Log.d(TAG, "Foreground service destroyed.");
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void refreshSessionBackground() {
        Log.i(TAG, "Starting periodic background session refresh...");
        String username = storageManager.getUsername();
        String password = storageManager.getPassword();
        
        if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
            Log.w(TAG, "Cannot refresh session: Credentials not found in storage.");
            return;
        }

        BydVehicleService service = BydServiceHolder.getInstance();
        if (service != null) {
            service.login(username, password, new BydApiCallback<String>() {
                @Override
                public void onSuccess(String newUserId) {
                    Log.i(TAG, "Periodic session refresh successful.");
                    // SessionListener will handle token storage automatically
                }

                @Override
                public void onError(String msg, Exception e) {
                    Log.e(TAG, "Periodic session refresh failed: " + msg, e);
                }
            });
        }
    }

    private void pollVehicleGpsBackground() {
        final String selectedVin = storageManager.getSelectedVin();
        String tempVin = selectedVin;
        if (tempVin == null || tempVin.isEmpty()) {
            String vins = storageManager.getVins();
            if (vins != null && !vins.isEmpty()) {
                tempVin = vins.split(",")[0];
            }
        }
        final String finalVin = tempVin;
        if (finalVin == null || finalVin.isEmpty()) {
            scheduleNextGpsPoll(5 * 60 * 1000L);
            return;
        }

        BydVehicleService service = BydServiceHolder.getInstance();
        if (service == null) {
            scheduleNextGpsPoll(5 * 60 * 1000L);
            return;
        }

        Log.d(TAG, "Periodic background GPS poll started. VIN: " + finalVin + ", current interval: " + (currentGpsPollIntervalMs / 1000) + "s");
        service.fetchGpsInfo(finalVin, new BydApiCallback<GpsInfo>() {
            @Override
            public void onSuccess(GpsInfo gps) {
                if (gps != null) {
                    double lat = gps.getLatitude();
                    double lng = gps.getLongitude();
                    long timestamp = gps.getTimestamp();

                    boolean isValid = (Math.abs(lat) >= 0.1 || Math.abs(lng) >= 0.1);
                    if (isValid) {
                        storageManager.setLastVehicleLat(lat);
                        storageManager.setLastVehicleLng(lng);
                        storageManager.setLastVehicleTime(timestamp);
                        storageManager.setLastVehicleSource("Background Fetch");
                        Log.i(TAG, "Periodic background GPS poll updated location: " + lat + ", " + lng);

                        if (storageManager.isGeofencingEnabled() && !isDrivingModeActive) {
                            registerOrUpdateGeofence(lat, lng);
                        }

                        if (timestamp == lastFetchedGpsTimestamp) {
                            if (isDrivingModeActive) {
                                unchangedGpsCount++;
                                if (unchangedGpsCount >= 2) {
                                    currentGpsPollIntervalMs = 60 * 1000L;
                                    Log.i(TAG, "Vehicle GPS timestamp unchanged (driving mode). Poll interval relaxed to 1 minute.");
                                }
                            } else {
                                currentGpsPollIntervalMs = Math.min(60 * 60 * 1000L, currentGpsPollIntervalMs * 2);
                                Log.i(TAG, "Vehicle GPS timestamp unchanged (" + timestamp + "). Backing off poll interval to " + (currentGpsPollIntervalMs / 60000) + " minutes.");
                            }
                        } else {
                            lastFetchedGpsTimestamp = timestamp;
                            if (isDrivingModeActive) {
                                currentGpsPollIntervalMs = 30 * 1000L;
                                unchangedGpsCount = 0;
                                Log.d(TAG, "Vehicle GPS timestamp changed (driving mode). Poll interval set to 30s.");
                            } else {
                                currentGpsPollIntervalMs = 5 * 60 * 1000L;
                                Log.d(TAG, "Vehicle GPS timestamp changed. Reset poll interval to 5 minutes.");
                            }
                        }
                    } else {
                        Log.d(TAG, "Periodic background GPS poll skipped: received invalid coordinates (0, 0)");
                        currentGpsPollIntervalMs = 5 * 60 * 1000L;
                    }
                }
                scheduleNextGpsPoll(currentGpsPollIntervalMs);
            }

            @Override
            public void onError(String msg, Exception e) {
                Log.w(TAG, "Periodic background GPS poll failed: " + msg);
                currentGpsPollIntervalMs = 5 * 60 * 1000L;
                scheduleNextGpsPoll(currentGpsPollIntervalMs);
            }
        });
    }

    private void recordLocationOnLock(String vin) {
        BydVehicleService service = BydServiceHolder.getInstance();
        if (service == null) {
            recordPhoneLocationFallback();
            return;
        }

        Log.i(TAG, "Attempting to record location on lock from Vehicle API...");
        service.fetchGpsInfo(vin, new BydApiCallback<GpsInfo>() {
            @Override
            public void onSuccess(GpsInfo gps) {
                if (gps != null) {
                    double lat = gps.getLatitude();
                    double lng = gps.getLongitude();
                    long timestamp = gps.getTimestamp();

                    boolean isValid = (Math.abs(lat) >= 0.1 || Math.abs(lng) >= 0.1);
                    if (isValid) {
                        storageManager.setLastVehicleLat(lat);
                        storageManager.setLastVehicleLng(lng);
                        storageManager.setLastVehicleTime(timestamp);
                        storageManager.setLastVehicleSource("Vehicle API");
                        Log.i(TAG, "Recorded location on lock (Vehicle API): " + lat + ", " + lng);
                        if (storageManager.isGeofencingEnabled()) {
                            registerOrUpdateGeofence(lat, lng);
                        }
                        return;
                    }
                }
                Log.w(TAG, "Vehicle GPS returned invalid coordinates on lock. Falling back to phone GPS...");
                recordPhoneLocationFallback();
            }

            @Override
            public void onError(String msg, Exception e) {
                Log.w(TAG, "Vehicle GPS API failed on lock: " + msg + ". Falling back to phone GPS...");
                recordPhoneLocationFallback();
            }
        });
    }

    private void recordPhoneLocationFallback() {
        double[] phoneLoc = getPhoneLocation();
        if (phoneLoc != null) {
            storageManager.setLastVehicleLat(phoneLoc[0]);
            storageManager.setLastVehicleLng(phoneLoc[1]);
            storageManager.setLastVehicleTime(System.currentTimeMillis());
            storageManager.setLastVehicleSource("Phone GPS");
            Log.i(TAG, "Recorded location on lock fallback (Phone GPS): " + phoneLoc[0] + ", " + phoneLoc[1]);
            if (storageManager.isGeofencingEnabled()) {
                registerOrUpdateGeofence(phoneLoc[0], phoneLoc[1]);
            }
        } else {
            Log.w(TAG, "Could not record location on lock: API failed and phone GPS was unavailable.");
        }
    }

    private double[] getPhoneLocation() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            
            // Check permissions explicitly using ContextCompat
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) 
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "Location permission not granted. Cannot fetch phone GPS location.");
                return null;
            }
            
            Location loc = null;
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            }
            if (loc == null && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            }
            
            if (loc != null) {
                return new double[] { loc.getLatitude(), loc.getLongitude() };
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting phone location", e);
        }
        return null;
    }

    private synchronized void startListeningLocation(long minTime, float minDistance) {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return;

            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) 
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "Location permission not granted. Cannot start location listening.");
                return;
            }

            lm.removeUpdates(locationListener);
            isLocationListening = false;

            boolean hasGps = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
            boolean hasNetwork = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);

            if (hasGps) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, minTime, minDistance, locationListener);
                isLocationListening = true;
                Log.i(TAG, "Location listener registered for GPS provider (interval: " + minTime + "ms, distance: " + minDistance + "m)");
            }
            if (hasNetwork) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, minTime, minDistance, locationListener);
                isLocationListening = true;
                Log.i(TAG, "Location listener registered for NETWORK provider (interval: " + minTime + "ms, distance: " + minDistance + "m)");
            }

            if (!isLocationListening) {
                Log.w(TAG, "No location provider enabled.");
            }
        } catch (Exception e) {
            Log.e(TAG, "Error starting location listening", e);
        }
    }

    private synchronized void stopListeningLocation() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                lm.removeUpdates(locationListener);
            }
            isLocationListening = false;
            Log.i(TAG, "Location listener stopped.");
        } catch (Exception e) {
            Log.e(TAG, "Error stopping location listening", e);
        }
    }

    private void checkInitialGeofenceState() {
        double carLat = storageManager.getLastVehicleLat();
        double carLng = storageManager.getLastVehicleLng();

        if (Math.abs(carLat) < 0.1 && Math.abs(carLng) < 0.1) {
            Log.i(TAG, "No valid vehicle location saved. Defaulting to inside geofence (always scanning).");
            enterGeofence();
            return;
        }

        Location bestLoc = null;
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm != null && androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) 
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Location gpsLoc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                Location netLoc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                if (gpsLoc != null && netLoc != null) {
                    bestLoc = gpsLoc.getTime() > netLoc.getTime() ? gpsLoc : netLoc;
                } else {
                    bestLoc = gpsLoc != null ? gpsLoc : netLoc;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting last known phone location", e);
        }

        if (bestLoc != null) {
            checkGeofenceTransition(bestLoc);
        } else {
            Log.w(TAG, "Could not determine initial phone location. Defaulting to inside geofence.");
            enterGeofence();
        }
    }

    private synchronized void scheduleNextGpsPoll(long delayMs) {
        gpsPollHandler.removeCallbacks(gpsPollRunnable);
        gpsPollHandler.postDelayed(gpsPollRunnable, delayMs);
    }

    private synchronized void registerOrUpdateGeofence(double lat, double lng) {
        if (geofenceManager == null) {
            geofenceManager = new GeofenceManager(this);
        }
        geofenceManager.registerGeofence(lat, lng)
            .addOnSuccessListener(aVoid -> {
                Log.i(TAG, "Play Services Geofence registered successfully at (" + lat + ", " + lng + ")");
                if (!usePlayServicesGeofencing) {
                    usePlayServicesGeofencing = true;
                    stopListeningLocation();
                    Log.i(TAG, "Switched to low-power Google Play Services Geofencing. LocationListener disabled.");
                }
            })
            .addOnFailureListener(e -> {
                Log.e(TAG, "Failed to register Play Services Geofence. Falling back to LocationManager.", e);
                usePlayServicesGeofencing = false;
                startListeningLocation(2 * 60 * 1000L, 50f);
            });
    }

    private synchronized void initializeGeofencing() {
        if (storageManager.isGeofencingEnabled()) {
            double lastLat = storageManager.getLastVehicleLat();
            double lastLng = storageManager.getLastVehicleLng();
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Geofence: initializing. Last saved parking: " + lastLat + ", " + lastLng);
            if (Math.abs(lastLat) >= 0.1 || Math.abs(lastLng) >= 0.1) {
                registerOrUpdateGeofence(lastLat, lastLng);
            } else {
                Log.i(TAG, "No valid vehicle location for geofencing. Fallback to inside geofence.");
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Geofence: No saved location, fallback to inside geofence.");
                enterGeofence();
            }
            checkInitialGeofenceState();
        } else {
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Geofence: Geofencing is disabled in settings.");
            if (geofenceManager != null) {
                geofenceManager.removeGeofence();
            }
            usePlayServicesGeofencing = false;
            stopListeningLocation();

            isInsideGeofence = false;
            isStationary = false;
            unregisterSignificantMotionSensor();
            motionSleepHandler.removeCallbacks(motionSleepRunnable);
            dutyCycleHandler.removeCallbacks(dutyCycleRunnable);
            isDutyCycleEnabled = false;

            adjustScanModeDynamically(true);
        }
    }

    private synchronized void checkGeofenceTransition(Location phoneLoc) {
        if (!storageManager.isGeofencingEnabled()) {
            return;
        }

        double carLat = storageManager.getLastVehicleLat();
        double carLng = storageManager.getLastVehicleLng();

        if (Math.abs(carLat) < 0.1 && Math.abs(carLng) < 0.1) {
            lastCalculatedDistance = null;
            if (!isInsideGeofence) {
                enterGeofence();
            }
            return;
        }

        float[] results = new float[1];
        Location.distanceBetween(phoneLoc.getLatitude(), phoneLoc.getLongitude(), carLat, carLng, results);
        float distance = results[0];
        lastCalculatedDistance = distance;

        Log.d(TAG, "Geofence check: Distance to vehicle is " + distance + "m. Current inside: " + isInsideGeofence);

        if (distance < 200.0f) {
            if (!isInsideGeofence) {
                Log.i(TAG, "Entering geofence (distance < 200m). Starting BLE scan.");
                enterGeofence();
            }
        } else {
            if (isInsideGeofence) {
                Log.i(TAG, "Exiting geofence (distance >= 200m). Stopping BLE scan.");
                exitGeofence();
            }
        }
    }

    private synchronized void enterGeofence() {
        com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Geofence: Entered geofence area. Starting scan.");
        isInsideGeofence = true;
        isStationary = false;
        unregisterSignificantMotionSensor();
        resetMotionSleepTimer();
        
        // Initial acceleration: 3 minutes of continuous high-speed scan
        isGeofenceAccelActive = true;
        geofenceAccelHandler.removeCallbacks(geofenceAccelRunnable);
        geofenceAccelHandler.postDelayed(geofenceAccelRunnable, 3 * 60 * 1000L);

        if (!usePlayServicesGeofencing) {
            startListeningLocation(30 * 1000L, 10f); // 30s / 10m
        }
        adjustScanModeDynamically(true);
    }

    private synchronized void exitGeofence() {
        flushRssiSummaryLog();
        com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Geofence: Exited geofence area. Stopping scan.");
        isInsideGeofence = false;
        isStationary = false;
        unregisterSignificantMotionSensor();
        motionSleepHandler.removeCallbacks(motionSleepRunnable);
        dutyCycleHandler.removeCallbacks(dutyCycleRunnable);
        isDutyCycleEnabled = false;

        stopScanning();
        bleTimeoutHandler.removeCallbacks(bleTimeoutRunnable);
        smoothedRssi = null;
        String reasonStr = "Outside geofence" + (lastCalculatedDistance != null ? String.format(java.util.Locale.US, " (distance: %.1fm)", lastCalculatedDistance) : "");
        updateState(old -> new ServiceStateSnapshot(
            old.isRunning,
            old.targetDeviceName,
            old.targetDeviceMac,
            null,
            null,
            old.proximityState,
            old.lastApiCallTime,
            old.lastApiCallResult,
            "Stopped",
            reasonStr
        ));
        
        if (!usePlayServicesGeofencing) {
            startListeningLocation(2 * 60 * 1000L, 50f); // 2m / 50m
        }
    }

    private synchronized void adjustScanModeDynamically(boolean force) {
        boolean geofenceEnabled = storageManager.isGeofencingEnabled();

        if (geofenceEnabled && !isInsideGeofence) {
            stopScanning();
            dutyCycleHandler.removeCallbacks(dutyCycleRunnable);
            isDutyCycleEnabled = false;
            String reasonStr = "Outside geofence" + (lastCalculatedDistance != null ? String.format(java.util.Locale.US, " (distance: %.1fm)", lastCalculatedDistance) : "");
            updateState(old -> old.copyWith(null, null, null, null, null, null, null, null, "Stopped", reasonStr));
            return;
        }
        
        if (isStationary) {
            stopScanning();
            dutyCycleHandler.removeCallbacks(dutyCycleRunnable);
            isDutyCycleEnabled = false;
            String reasonStr = "Stationary" + (geofenceEnabled ? " inside geofence" : " (Geofencing disabled)") + (lastCalculatedDistance != null ? String.format(java.util.Locale.US, " (distance: %.1fm)", lastCalculatedDistance) : "");
            updateState(old -> old.copyWith(null, null, null, null, null, null, null, null, "Stopped", reasonStr));
            return;
        }

        if (smoothedRssi == null) {
            if (geofenceEnabled) {
                if (isGeofenceAccelActive) {
                    // Acceleration mode: Continuous high-speed scan
                    dutyCycleHandler.removeCallbacks(dutyCycleRunnable);
                    isDutyCycleEnabled = false;
                    startScanning(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY, force);
                    String reasonStr = "Geofence initial acceleration (3 min continuous)" + (lastCalculatedDistance != null ? String.format(java.util.Locale.US, " (distance: %.1fm)", lastCalculatedDistance) : "");
                    updateState(old -> old.copyWith(null, null, null, null, null, null, null, null, "Low Latency", reasonStr));
                    return;
                }

                if (!isDutyCycleEnabled) {
                    isDutyCycleEnabled = true;
                    isDutyCycleScanning = true;
                    dutyCycleHandler.removeCallbacks(dutyCycleRunnable);
                    Log.d(TAG, "Duty cycle: Init BLE scan for 10 seconds.");
                    startScanning(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY, force);
                    dutyCycleHandler.postDelayed(dutyCycleRunnable, 10000L);
                }
                String modeStr = isDutyCycleScanning ? "Scanning (Duty Cycle)" : "Paused (Duty Cycle)";
                String reasonStr = "Inside geofence: disconnected" + (lastCalculatedDistance != null ? String.format(java.util.Locale.US, " (distance: %.1fm)", lastCalculatedDistance) : "");
                updateState(old -> old.copyWith(null, null, null, null, null, null, null, null, modeStr, reasonStr));
            } else {
                dutyCycleHandler.removeCallbacks(dutyCycleRunnable);
                isDutyCycleEnabled = false;

                int userScanModeSetting = storageManager.getBleScanMode();
                int androidScanMode;
                String modeName;
                if (userScanModeSetting == 0) {
                    androidScanMode = android.bluetooth.le.ScanSettings.SCAN_MODE_BALANCED;
                    modeName = "Balanced";
                } else if (userScanModeSetting == 2) {
                    androidScanMode = android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_POWER;
                    modeName = "Low Power";
                } else {
                    androidScanMode = android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY;
                    modeName = "Low Latency";
                }

                startScanning(androidScanMode, force);
                updateState(old -> old.copyWith(null, null, null, null, null, null, null, null, modeName, "Geofencing disabled: scanning"));
            }
        } else {
            if (isDutyCycleEnabled) {
                dutyCycleHandler.removeCallbacks(dutyCycleRunnable);
                isDutyCycleEnabled = false;
            }

            // Always use Low Latency mode when connected to ensure instant response 
            // when approaching or leaving, without causing rapid scan restarts.
            int targetMode = android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY;
            String modeStr = "Low Latency";
            String tempReasonStr = String.format(java.util.Locale.US, "Connected (RSSI: %.1fdBm)", smoothedRssi);

            if (geofenceEnabled && lastCalculatedDistance != null) {
                tempReasonStr += String.format(java.util.Locale.US, " (distance: %.1fm)", lastCalculatedDistance);
            } else if (!geofenceEnabled) {
                tempReasonStr += " (Geofencing disabled)";
            }

            final String finalModeStr = modeStr;
            final String finalReasonStr = tempReasonStr;
            startScanning(targetMode, force);
            updateState(old -> old.copyWith(null, null, null, null, null, null, null, null, finalModeStr, finalReasonStr));
        }
    }

    private synchronized void onBleSignalLost() {
        flushRssiSummaryLog();
        smoothedRssi = null;
        synchronized (rssiWindow) {
            rssiWindow.clear();
            consecutiveRejections = 0;
        }
        com.poorgrammera.bydautolock.log.LogManager.log(TAG, "BLE signal lost.");
        updateState(old -> new ServiceStateSnapshot(
            old.isRunning,
            old.targetDeviceName,
            old.targetDeviceMac,
            null,
            null,
            old.proximityState,
            old.lastApiCallTime,
            old.lastApiCallResult
        ));

        if ("NEAR".equals(currentProximityState)) {
            if (!isSignalLossGraceActive) {
                isSignalLossGraceActive = true;
                Log.w(TAG, "BLE signal lost while NEAR. Starting 2 minutes grace period before locking.");
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "BLE signal lost while NEAR. Starting 2 minutes grace period.");
                updateNotification("Car: " + (targetName != null ? targetName : "Unknown"), "Status: Signal Lost (Grace Period)");
                signalLossGraceHandler.removeCallbacks(signalLossGraceRunnable);
                signalLossGraceHandler.postDelayed(signalLossGraceRunnable, SIGNAL_LOSS_GRACE_PERIOD_MS);
            }
        }

        boolean geofenceEnabled = storageManager.isGeofencingEnabled();
        if (isDrivingModeActive && geofenceEnabled) {
            isInsideGeofence = true;
            com.poorgrammera.bydautolock.log.LogManager.log(TAG, "BLE lost after driving. Setting isInsideGeofence = true.");
        }

        if ((geofenceEnabled && isInsideGeofence) || !geofenceEnabled) {
            adjustScanModeDynamically(true);
            resetMotionSleepTimer();
        }

        if (isDrivingModeActive) {
            Log.i(TAG, "BLE signal lost during driving mode. Starting 30s grace period before restoring geofence.");
            drivingModeHandler.removeCallbacks(drivingModeTimeoutRunnable);
            drivingModeHandler.postDelayed(drivingModeTimeoutRunnable, 30 * 1000L);
        }
    }

    private synchronized void restoreGeofenceAfterDrive() {
        Log.i(TAG, "Restoring geofence after drive.");
        com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Restoring geofence after drive.");
        currentGpsPollIntervalMs = 5 * 60 * 1000L;
        if (storageManager.isGeofencingEnabled()) {
            double lastLat = storageManager.getLastVehicleLat();
            double lastLng = storageManager.getLastVehicleLng();
            long lastTime = storageManager.getLastVehicleTime();
            
            boolean isStale = (System.currentTimeMillis() - lastTime > 5 * 60 * 1000L);
            if (Math.abs(lastLat) < 0.1 || Math.abs(lastLng) < 0.1 || isStale) {
                double[] phoneLoc = getPhoneLocation();
                if (phoneLoc != null) {
                    lastLat = phoneLoc[0];
                    lastLng = phoneLoc[1];
                    storageManager.setLastVehicleLat(lastLat);
                    storageManager.setLastVehicleLng(lastLng);
                    storageManager.setLastVehicleTime(System.currentTimeMillis());
                    storageManager.setLastVehicleSource("Phone GPS (BLE Lost)");
                    Log.i(TAG, "Stale/invalid vehicle GPS on BLE disconnect. Using phone GPS fallback: " + lastLat + ", " + lastLng);
                    com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Stale/invalid vehicle GPS on BLE disconnect. Using phone GPS fallback: " + lastLat + ", " + lastLng);
                }
            }

            if (Math.abs(lastLat) >= 0.1 || Math.abs(lastLng) >= 0.1) {
                registerOrUpdateGeofence(lastLat, lastLng);
            } else {
                Log.w(TAG, "No valid coordinates for geofence restore.");
                com.poorgrammera.bydautolock.log.LogManager.log(TAG, "Warning: No valid coordinates for geofence restore.");
            }
        }
    }

    private synchronized void resetBleTimeout() {
        bleTimeoutHandler.removeCallbacks(bleTimeoutRunnable);
        if (storageManager.isGeofencingEnabled()) {
            if (isInsideGeofence) {
                bleTimeoutHandler.postDelayed(bleTimeoutRunnable, 10000L);
            }
        } else {
            bleTimeoutHandler.postDelayed(bleTimeoutRunnable, 10000L);
        }
    }

    private void registerSignificantMotionSensor() {
        if (sensorManager != null && motionSensor != null && !isMotionSensorRegistered) {
            try {
                boolean success = sensorManager.requestTriggerSensor(motionTriggerListener, motionSensor);
                if (success) {
                    isMotionSensorRegistered = true;
                    Log.d(TAG, "Significant motion sensor registered successfully.");
                } else {
                    Log.w(TAG, "Failed to request trigger for Significant Motion sensor.");
                }
            } catch (Exception e) {
                Log.e(TAG, "Error registering significant motion sensor", e);
            }
        }
    }

    private void unregisterSignificantMotionSensor() {
        if (sensorManager != null && motionSensor != null && isMotionSensorRegistered) {
            try {
                sensorManager.cancelTriggerSensor(motionTriggerListener, motionSensor);
                isMotionSensorRegistered = false;
                Log.d(TAG, "Significant motion sensor unregistered.");
            } catch (Exception e) {
                Log.e(TAG, "Error unregistering significant motion sensor", e);
            }
        }
    }

    private void resetMotionSleepTimer() {
        motionSleepHandler.removeCallbacks(motionSleepRunnable);
        if (!storageManager.isGeofencingEnabled() || isInsideGeofence) {
            if (smoothedRssi == null) {
                motionSleepHandler.postDelayed(motionSleepRunnable, STATIONARY_TIMEOUT_MS);
            }
        }
    }

    private void vibrate(int count) {
        Vibrator vibrator;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vibratorManager = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            vibrator = vibratorManager.getDefaultVibrator();
        } else {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }

        if (vibrator != null && vibrator.hasVibrator()) {
            if (count == 1) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(200);
                }
            } else if (count == 2) {
                long[] pattern = {0, 200, 100, 200};
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1));
                } else {
                    vibrator.vibrate(pattern, -1);
                }
            }
        }
    }
}
