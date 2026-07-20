package com.poorgrammera.bydautolock;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.poorgrammera.bydautolock.bydapi.BydApiCallback;
import com.poorgrammera.bydautolock.bydapi.BydServiceHolder;
import com.poorgrammera.bydautolock.bydapi.BydVehicleService;
import com.poorgrammera.bydautolock.databinding.ActivityMainBinding;
import com.poorgrammera.bydautolock.model.GpsInfo;
import com.poorgrammera.bydautolock.service.AutoLockForegroundService;
import com.poorgrammera.bydautolock.storage.StorageManager;
import com.poorgrammera.bydautolock.ui.SettingAuthActivity;
import com.poorgrammera.bydautolock.ui.SettingBluetoothActivity;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;
    private StorageManager storageManager;

    private final StringBuilder logHistory = new StringBuilder();
    private int logLineCount = 0;
    private String lastLoggedScanMode = null;
    private String lastLoggedReason = null;
    private boolean isAcRunning = false;

    private final BroadcastReceiver bluetoothReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction())) {
                int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                updateBluetoothWarningUI(state == BluetoothAdapter.STATE_ON);
            }
        }
    };

    private final AutoLockForegroundService.StateListener stateListener = new AutoLockForegroundService.StateListener() {
        @Override
        public void onStateUpdated(AutoLockForegroundService.ServiceStateSnapshot state) {
            runOnUiThread(() -> {
                BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
                boolean isBtOn = ba != null && ba.isEnabled();

                if (state.isRunning) {
                    if (!isBtOn) {
                        binding.tvServiceDesc.setText(getString(R.string.bt_disabled_warning));
                        binding.tvServiceDesc.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.action_lock));
                    } else {
                        binding.tvServiceDesc.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.text_secondary));
                        binding.tvServiceDesc.setText(getString(R.string.service_monitoring, (state.targetDeviceName != null ? state.targetDeviceName : "Unknown")));
                    }
                    binding.layoutTelemetryCard.setVisibility(View.VISIBLE);

                    if (state.rawRssi != null) {
                        binding.tvRawRssi.setText(getString(R.string.raw_rssi_label, String.valueOf(state.rawRssi)));
                    } else {
                        binding.tvRawRssi.setText(getString(R.string.raw_rssi_placeholder));
                    }

                    if (state.smoothedRssi != null) {
                        binding.tvSmoothedRssi.setText(getString(R.string.smoothed_rssi_label, String.format(Locale.getDefault(), "%.1f", state.smoothedRssi)));
                        // Map RSSI (-100 to -40) to progress bar progress (0 to 60)
                        int progress = (int) (state.smoothedRssi + 100);
                        progress = Math.max(0, Math.min(60, progress));
                        binding.pbRssiStrength.setProgress(progress);
                    } else {
                        binding.tvSmoothedRssi.setText(getString(R.string.smoothed_rssi_placeholder));
                        binding.pbRssiStrength.setProgress(0);
                    }

                    if ("NEAR".equals(state.proximityState)) {
                        binding.tvProximityState.setText(getString(R.string.zone_state_near));
                        binding.tvProximityState.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.action_unlock));
                    } else {
                        binding.tvProximityState.setText(getString(R.string.zone_state_far));
                        binding.tvProximityState.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.action_lock));
                    }

                    if (state.lastApiCallResult != null) {
                        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
                        String timeStr = state.lastApiCallTime > 0 ? " at " + sdf.format(new Date(state.lastApiCallTime)) : "";
                        binding.tvLastApiCall.setText(getString(R.string.last_command_label, state.lastApiCallResult + timeStr));
                    } else {
                        binding.tvLastApiCall.setText(getString(R.string.last_command_placeholder));
                    }

                    appendConsoleLog(state.currentScanMode, state.scanModeReason);
                } else {
                    if (!isBtOn && storageManager.isServiceEnabled()) {
                        binding.tvServiceDesc.setText(getString(R.string.bt_disabled_warning));
                        binding.tvServiceDesc.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.action_lock));
                    } else {
                        binding.tvServiceDesc.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.text_secondary));
                        binding.tvServiceDesc.setText(getString(R.string.service_inactive));
                    }
                    binding.layoutTelemetryCard.setVisibility(View.GONE);
                    appendConsoleLog("Stopped", "Service is inactive");
                }
            });
        }
    };

    private void appendConsoleLog(String scanMode, String reason) {
        if (scanMode == null || reason == null) return;
        if (scanMode.equals(lastLoggedScanMode) && reason.equals(lastLoggedReason)) {
            return;
        }
        lastLoggedScanMode = scanMode;
        lastLoggedReason = reason;

        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        String time = sdf.format(new Date());

        String logLine = String.format("[%s] Mode: %s | %s\n", time, scanMode, reason);

        if (logLineCount >= 30) {
            int firstLineBreak = logHistory.indexOf("\n");
            if (firstLineBreak != -1) {
                logHistory.delete(0, firstLineBreak + 1);
                logLineCount--;
            }
        }

        logHistory.append(logLine);
        logLineCount++;

        runOnUiThread(() -> {
            binding.tvConsoleText.setText(logHistory.toString());
            binding.svConsole.post(() -> binding.svConsole.fullScroll(View.FOCUS_DOWN));
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        storageManager = ((BydAutoLockApplication) getApplication()).getStorageManager();

        if (!storageManager.hasCredentials()) {
            startActivity(new Intent(this, SettingAuthActivity.class));
            finish();
            return;
        }

        if (storageManager.getDeviceMac() == null || storageManager.getDeviceMac().isEmpty()) {
            startActivity(new Intent(this, SettingBluetoothActivity.class));
            finish();
            return;
        }

        setupAcSelectors();
        setupServiceSwitch();
        setupManualControls();
        setupSettingsShortcuts();
        setupBatteryWarning();
        setupGpsControls();
        setupGeofencing();
        setupVehicleSwitcher();
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkBatteryOptimization();
        displayLastSavedLocation();
        fetchGpsInfo();
        BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
        updateBluetoothWarningUI(ba != null && ba.isEnabled());
        ContextCompat.registerReceiver(this, bluetoothReceiver, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED);

        if (storageManager.isServiceEnabled()) {
            Intent serviceIntent = new Intent(this, AutoLockForegroundService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
            AutoLockForegroundService.registerListener(stateListener);
        } else {
            binding.layoutTelemetryCard.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onPause() {
        unregisterReceiver(bluetoothReceiver);
        AutoLockForegroundService.unregisterListener(stateListener);
        super.onPause();
    }

    private void setupAcSelectors() {
        // Build A/C temperature range (16.0C to 30.0C, step 0.5)
        List<String> temps = new ArrayList<>();
        for (double t = 17.0; t <= 27.0; t += 0.5) {
            temps.add(String.format(Locale.getDefault(), "%.1f°C", t));
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, temps);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spAcTemp.setAdapter(adapter);

        float savedTemp = storageManager.getAcTargetTemp();
        for (int i = 0; i < temps.size(); i++) {
            try {
                float val = Float.parseFloat(temps.get(i).replace("°C", ""));
                if (Math.abs(val - savedTemp) < 0.1) {
                    binding.spAcTemp.setSelection(i);
                    break;
                }
            } catch (NumberFormatException e) {
                e.printStackTrace();
            }
        }

        binding.spAcTemp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                try {
                    float val = Float.parseFloat(temps.get(position).replace("°C", ""));
                    storageManager.setAcTargetTemp(val);
                } catch (NumberFormatException e) {
                    e.printStackTrace();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        // Build A/C duration options from resources
        String[] durationOptions = getResources().getStringArray(R.array.ac_duration_options);
        ArrayAdapter<String> durationAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, durationOptions);
        durationAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spAcDuration.setAdapter(durationAdapter);

        int savedDuration = storageManager.getAcDuration();
        int durationIndex = 0; // Default 15 mins (index 1)
        int[] durationValues = {10, 15, 20, 25, 30};
        for (int i = 0; i < durationValues.length; i++) {
            if (durationValues[i] == savedDuration) {
                durationIndex = i;
                break;
            }
        }
        binding.spAcDuration.setSelection(durationIndex);

        binding.spAcDuration.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < durationValues.length) {
                    storageManager.setAcDuration(durationValues[position]);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        // Build A/C wind options from resources
        String[] windOptions = getResources().getStringArray(R.array.ac_wind_options);
        ArrayAdapter<String> windAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, windOptions);
        windAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spAcWind.setAdapter(windAdapter);

        int savedWindLevel = storageManager.getAcWindLevel();
        if (savedWindLevel >= 0 && savedWindLevel < windOptions.length) {
            binding.spAcWind.setSelection(savedWindLevel);
        }

        binding.spAcWind.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                storageManager.setAcWindLevel(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        // Build A/C cycle options from resources
        String[] cycleOptions = getResources().getStringArray(R.array.ac_cycle_mode_options);
        ArrayAdapter<String> cycleAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, cycleOptions);
        cycleAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spAcCycleMode.setAdapter(cycleAdapter);

        int savedCycleMode = storageManager.getAcCycleMode();
        // 2 (Recirculate) maps to position 0, 1 (Fresh Air) maps to position 1
        int cycleSelection = (savedCycleMode == 1) ? 1 : 0;
        binding.spAcCycleMode.setSelection(cycleSelection);

        binding.spAcCycleMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                // position 0 -> cycleMode 2 (Recirculate), position 1 -> cycleMode 1 (Fresh Air)
                int mode = (position == 1) ? 1 : 2;
                storageManager.setAcCycleMode(mode);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        binding.cbAutoAc.setChecked(storageManager.isAutoAcOnUnlock());
        binding.cbAutoAc.setOnCheckedChangeListener((buttonView, isChecked) -> storageManager.setAutoAcOnUnlock(isChecked));

        binding.cbAutoAcOff.setChecked(storageManager.isAutoAcOffOnLock());
        binding.cbAutoAcOff.setOnCheckedChangeListener((buttonView, isChecked) -> storageManager.setAutoAcOffOnLock(isChecked));

        binding.cbAutoUnlock.setChecked(storageManager.isAutoUnlockOnApproach());
        binding.cbAutoUnlock.setOnCheckedChangeListener((buttonView, isChecked) -> storageManager.setAutoUnlockOnApproach(isChecked));

        binding.cbAutoLock.setChecked(storageManager.isAutoLockOnDeparture());
        binding.cbAutoLock.setOnCheckedChangeListener((buttonView, isChecked) -> storageManager.setAutoLockOnDeparture(isChecked));

        boolean isLogEnabled = storageManager.isDebugLoggingEnabled();
        binding.cbDebugLogging.setChecked(isLogEnabled);
        binding.btnViewLogs.setVisibility(isLogEnabled ? View.VISIBLE : View.GONE);
        binding.cbDebugLogging.setOnCheckedChangeListener((buttonView, isChecked) -> {
            storageManager.setDebugLoggingEnabled(isChecked);
            binding.btnViewLogs.setVisibility(isChecked ? View.VISIBLE : View.GONE);
        });
    }

    private void setupServiceSwitch() {
        binding.switchService.setChecked(storageManager.isServiceEnabled());
        updateServiceLabel(storageManager.isServiceEnabled());

        binding.switchService.setOnCheckedChangeListener((buttonView, isChecked) -> {
            storageManager.setServiceEnabled(isChecked);
            updateServiceLabel(isChecked);

            Intent serviceIntent = new Intent(MainActivity.this, AutoLockForegroundService.class);
            if (isChecked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent);
                } else {
                    startService(serviceIntent);
                }
                AutoLockForegroundService.registerListener(stateListener);
            } else {
                AutoLockForegroundService.unregisterListener(stateListener);
                stopService(serviceIntent);
                binding.layoutTelemetryCard.setVisibility(View.GONE);
            }
        });
    }

    private void updateServiceLabel(boolean isChecked) {
        if (isChecked) {
            binding.tvServiceDesc.setText(getString(R.string.service_active));
        } else {
            binding.tvServiceDesc.setText(getString(R.string.service_inactive));
        }
    }

    private String getTargetVin() {
        String vin = storageManager.getSelectedVin();
        if (vin == null || vin.isEmpty()) {
            String vins = storageManager.getVins();
            if (vins != null && !vins.isEmpty()) {
                vin = vins.split(",")[0];
            }
        }
        return vin;
    }

    private void setupManualControls() {
        binding.btnManualUnlock.setOnClickListener(v -> {
            String vin = getTargetVin();
            String pin = storageManager.getPin();
            if (vin == null || pin == null) {
                Toast.makeText(this, getString(R.string.toast_config_incomplete), Toast.LENGTH_SHORT).show();
                return;
            }

            binding.btnManualUnlock.setEnabled(false);
            binding.tvLastApiCall.setText(getString(R.string.status_sending_unlock));
            
            BydVehicleService service = BydServiceHolder.getInstance();
            if (service != null) {
                service.unlock(vin, pin, new BydApiCallback<>() {
                    @Override
                    public void onSuccess(Boolean result) {
                        runOnUiThread(() -> {
                            binding.btnManualUnlock.setEnabled(true);
                            Toast.makeText(MainActivity.this, result ? getString(R.string.toast_unlock_success) : getString(R.string.toast_unlock_failed), Toast.LENGTH_SHORT).show();
                            binding.tvLastApiCall.setText(result ? getString(R.string.toast_unlock_success) : getString(R.string.toast_unlock_failed));
                        });
                    }

                    @Override
                    public void onError(String msg, Exception e) {
                        runOnUiThread(() -> {
                            binding.btnManualUnlock.setEnabled(true);
                            Toast.makeText(MainActivity.this, getString(R.string.toast_error, msg), Toast.LENGTH_SHORT).show();
                            binding.tvLastApiCall.setText(getString(R.string.status_unlock_error, msg));
                        });
                    }
                });
            }
        });

        binding.btnManualLock.setOnClickListener(v -> {
            String vin = getTargetVin();
            String pin = storageManager.getPin();
            if (vin == null || pin == null) {
                Toast.makeText(this, getString(R.string.toast_config_incomplete), Toast.LENGTH_SHORT).show();
                return;
            }

            binding.btnManualLock.setEnabled(false);
            binding.tvLastApiCall.setText(getString(R.string.status_sending_lock));

            BydVehicleService service = BydServiceHolder.getInstance();
            if (service != null) {
                service.lock(vin, pin, new BydApiCallback<>() {
                    @Override
                    public void onSuccess(Boolean result) {
                        runOnUiThread(() -> {
                            binding.btnManualLock.setEnabled(true);
                            Toast.makeText(MainActivity.this, result ? getString(R.string.toast_lock_success) : getString(R.string.toast_lock_failed), Toast.LENGTH_SHORT).show();
                            binding.tvLastApiCall.setText(result ? getString(R.string.toast_lock_success) : getString(R.string.toast_lock_failed));
                        });
                    }

                    @Override
                    public void onError(String msg, Exception e) {
                        runOnUiThread(() -> {
                            binding.btnManualLock.setEnabled(true);
                            Toast.makeText(MainActivity.this, getString(R.string.toast_error, msg), Toast.LENGTH_SHORT).show();
                            binding.tvLastApiCall.setText(getString(R.string.status_lock_error, msg));
                        });
                    }
                });
            }
        });

        binding.btnEngineOff.setOnClickListener(v -> {
            String vin = getTargetVin();
            String pin = storageManager.getPin();
            if (vin == null || pin == null) {
                Toast.makeText(this, getString(R.string.toast_config_incomplete), Toast.LENGTH_SHORT).show();
                return;
            }

            binding.btnEngineOff.setEnabled(false);
            binding.tvLastApiCall.setText(getString(R.string.status_sending_engine_off));

            BydVehicleService service = BydServiceHolder.getInstance();
            if (service != null) {
                service.turnOffEngine(vin, pin, new BydApiCallback<>() {
                    @Override
                    public void onSuccess(Boolean result) {
                        runOnUiThread(() -> {
                            binding.btnEngineOff.setEnabled(true);
                            Toast.makeText(MainActivity.this, result ? getString(R.string.toast_engine_off_success) : getString(R.string.toast_engine_off_failed, "실패"), Toast.LENGTH_SHORT).show();
                            binding.tvLastApiCall.setText(result ? getString(R.string.toast_engine_off_success) : getString(R.string.toast_engine_off_failed, "실패"));
                        });
                    }

                    @Override
                    public void onError(String msg, Exception e) {
                        runOnUiThread(() -> {
                            binding.btnEngineOff.setEnabled(true);
                            Toast.makeText(MainActivity.this, getString(R.string.toast_engine_off_failed, msg), Toast.LENGTH_SHORT).show();
                            binding.tvLastApiCall.setText(getString(R.string.toast_engine_off_failed, msg));
                        });
                    }
                });
            }
        });

        binding.btnAcToggle.setOnClickListener(v -> {
            String vin = getTargetVin();
            String pin = storageManager.getPin();
            if (vin == null || pin == null) {
                Toast.makeText(this, getString(R.string.toast_config_incomplete), Toast.LENGTH_SHORT).show();
                return;
            }

            binding.btnAcToggle.setEnabled(false);
            BydVehicleService service = BydServiceHolder.getInstance();
            if (service == null) return;

            if (!isAcRunning) {
                double temp = storageManager.getAcTargetTemp();
                int windLevelVal = storageManager.getAcWindLevel();
                Integer windLevel = windLevelVal > 0 ? windLevelVal : null;
                int cycleMode = storageManager.getAcCycleMode();
                binding.tvAcStatus.setText(getString(R.string.status_sending_ac_start));
                int duration = storageManager.getAcDuration();
                service.startClimate(vin, temp, duration, cycleMode, windLevel, pin, new BydApiCallback<>() {
                    @Override
                    public void onSuccess(Boolean result) {
                        runOnUiThread(() -> {
                            binding.btnAcToggle.setEnabled(true);
                            if (result) {
                                isAcRunning = true;
                                binding.btnAcToggle.setText(getString(R.string.btn_stop_ac));
                                binding.tvAcStatus.setText(getString(R.string.ac_status_running, String.format(Locale.getDefault(), "%.1f", temp)));
                                Toast.makeText(MainActivity.this, getString(R.string.toast_ac_start), Toast.LENGTH_SHORT).show();
                            } else {
                                binding.tvAcStatus.setText(getString(R.string.status_ac_start_failed));
                                Toast.makeText(MainActivity.this, getString(R.string.status_ac_start_failed), Toast.LENGTH_SHORT).show();
                            }
                        });
                    }

                    @Override
                    public void onError(String msg, Exception e) {
                        runOnUiThread(() -> {
                            binding.btnAcToggle.setEnabled(true);
                            binding.tvAcStatus.setText(getString(R.string.status_ac_error, msg));
                            Toast.makeText(MainActivity.this, getString(R.string.status_ac_error, msg), Toast.LENGTH_SHORT).show();
                        });
                    }
                });
            } else {
                binding.tvAcStatus.setText(getString(R.string.status_sending_ac_stop));
                service.stopClimate(vin, pin, new BydApiCallback<>() {
                    @Override
                    public void onSuccess(Boolean result) {
                        runOnUiThread(() -> {
                            binding.btnAcToggle.setEnabled(true);
                            if (result) {
                                isAcRunning = false;
                                binding.btnAcToggle.setText(getString(R.string.btn_start_ac));
                                binding.tvAcStatus.setText(getString(R.string.ac_status_stopped));
                                Toast.makeText(MainActivity.this, getString(R.string.toast_ac_stop), Toast.LENGTH_SHORT).show();
                            } else {
                                binding.tvAcStatus.setText(getString(R.string.status_ac_stop_failed));
                                Toast.makeText(MainActivity.this, getString(R.string.status_ac_stop_failed), Toast.LENGTH_SHORT).show();
                            }
                        });
                    }

                    @Override
                    public void onError(String msg, Exception e) {
                        runOnUiThread(() -> {
                            binding.btnAcToggle.setEnabled(true);
                            binding.tvAcStatus.setText(getString(R.string.status_ac_error, msg));
                            Toast.makeText(MainActivity.this, getString(R.string.status_ac_error, msg), Toast.LENGTH_SHORT).show();
                        });
                    }
                });
            }
        });
    }

    private void setupSettingsShortcuts() {
        binding.btnSettingsAuth.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, SettingAuthActivity.class);
            startActivity(intent);
        });

        binding.btnSettingsBluetooth.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, SettingBluetoothActivity.class);
            startActivity(intent);
        });

        binding.btnViewLogs.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, com.poorgrammera.bydautolock.ui.LogActivity.class);
            startActivity(intent);
        });
    }

    private void setupBatteryWarning() {
        binding.btnFixBattery.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    Intent intent = new Intent();
                    intent.setAction(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    intent.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                } catch (Exception e) {
                    try {
                        Intent intent = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                        startActivity(intent);
                    } catch (Exception ex) {
                        Toast.makeText(this, "Could not open battery settings", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
    }

    private void checkBatteryOptimization() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                boolean isIgnoring = pm.isIgnoringBatteryOptimizations(getPackageName());
                binding.layoutBatteryWarning.setVisibility(isIgnoring ? View.GONE : View.VISIBLE);
            } else {
                binding.layoutBatteryWarning.setVisibility(View.GONE);
            }
        } else {
            binding.layoutBatteryWarning.setVisibility(View.GONE);
        }
    }

    private void setupGpsControls() {
        binding.btnRefreshGps.setOnClickListener(v -> fetchGpsInfo());
    }

    private void fetchGpsInfo() {
        String vin = getTargetVin();
        if (vin == null || vin.isEmpty()) {
            binding.tvGpsStatus.setText(getString(R.string.gps_status_no_vin));
            binding.tvGpsStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            binding.tvGpsWarning.setVisibility(View.GONE);
            binding.btnOpenMaps.setEnabled(false);
            displayLastSavedLocation();
            return;
        }

        binding.tvGpsStatus.setText(getString(R.string.gps_status_loading));
        binding.tvGpsStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        binding.tvGpsWarning.setVisibility(View.GONE);
        binding.btnOpenMaps.setEnabled(false);

        BydVehicleService service = BydServiceHolder.getInstance();
        if (service != null) {
            service.fetchGpsInfo(vin, new BydApiCallback<GpsInfo>() {
                @Override
                public void onSuccess(GpsInfo gps) {
                    runOnUiThread(() -> {
                        if (gps == null) {
                            binding.tvGpsStatus.setText(getString(R.string.gps_status_error));
                            binding.tvGpsStatus.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.action_lock));
                            displayLastSavedLocation();
                            return;
                        }

                        double lat = gps.getLatitude();
                        double lng = gps.getLongitude();
                        long timestamp = gps.getTimestamp();

                        binding.tvGpsLatitude.setText(String.format(Locale.getDefault(), "%.6f", lat));
                        binding.tvGpsLongitude.setText(String.format(Locale.getDefault(), "%.6f", lng));
                        
                        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                        binding.tvGpsUpdated.setText(sdf.format(new Date(timestamp)));

                        // Validation:
                        // 1. Invalid coordinates: Null Island check (latitude and longitude both near 0.0)
                        boolean isInvalid = (Math.abs(lat) < 0.1 && Math.abs(lng) < 0.1);
                        // 2. Stale coordinates check: older than 30 minutes
                        boolean isStale = (System.currentTimeMillis() - timestamp > 30 * 60 * 1000L);

                        if (isInvalid) {
                            binding.tvGpsStatus.setText(getString(R.string.gps_status_invalid));
                            binding.tvGpsStatus.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.action_lock));
                            binding.tvGpsWarning.setText(getString(R.string.gps_invalid_warning));
                            binding.tvGpsWarning.setVisibility(View.VISIBLE);
                            binding.btnOpenMaps.setEnabled(false);
                            displayLastSavedLocation();
                        } else {
                            binding.tvGpsStatus.setText(getString(R.string.gps_status_valid));
                            binding.tvGpsStatus.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.action_unlock));
                            
                            if (isStale) {
                                binding.tvGpsWarning.setText(getString(R.string.gps_stale_warning));
                                binding.tvGpsWarning.setVisibility(View.VISIBLE);
                            } else {
                                binding.tvGpsWarning.setVisibility(View.GONE);
                            }
                            
                            binding.btnOpenMaps.setEnabled(true);
                            binding.btnOpenMaps.setText(getString(R.string.btn_open_in_google_maps));
                            setupOpenMapsButton(lat, lng);
                            displayLastSavedLocation();
                        }
                    });
                }

                @Override
                public void onError(String msg, Exception e) {
                    runOnUiThread(() -> {
                        binding.tvGpsStatus.setText(getString(R.string.gps_status_error));
                        binding.tvGpsStatus.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.action_lock));
                        binding.tvGpsWarning.setText(getString(R.string.gps_error_desc, msg));
                        binding.tvGpsWarning.setVisibility(View.VISIBLE);
                        binding.btnOpenMaps.setEnabled(false);
                        displayLastSavedLocation();
                    });
                }
            });
        } else {
            binding.tvGpsStatus.setText(getString(R.string.gps_status_error));
            binding.tvGpsStatus.setTextColor(ContextCompat.getColor(this, R.color.action_lock));
            displayLastSavedLocation();
        }
    }

    private void setupOpenMapsButton(double lat, double lng) {
        binding.btnOpenMaps.setOnClickListener(v -> {
            String uri = String.format(Locale.US, "geo:%f,%f?q=%f,%f(BYD Vehicle)", lat, lng, lat, lng);
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
            intent.setPackage("com.google.android.apps.maps");
            if (intent.resolveActivity(getPackageManager()) != null) {
                startActivity(intent);
            } else {
                // fallback web link
                String webUri = String.format(Locale.US, "https://www.google.com/maps/search/?api=1&query=%f,%f", lat, lng);
                Intent webIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(webUri));
                startActivity(webIntent);
            }
        });
    }

    private void displayLastSavedLocation() {
        double lat = storageManager.getLastVehicleLat();
        double lng = storageManager.getLastVehicleLng();
        long time = storageManager.getLastVehicleTime();
        String source = storageManager.getLastVehicleSource();

        if (Math.abs(lat) >= 0.1 || Math.abs(lng) >= 0.1) {
            binding.tvLastGpsLatitude.setText(String.format(Locale.getDefault(), "%.6f", lat));
            binding.tvLastGpsLongitude.setText(String.format(Locale.getDefault(), "%.6f", lng));
            
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            binding.tvLastGpsUpdated.setText(sdf.format(new Date(time)));
            
            String localizedSource = source != null ? source : "Unknown";
            if ("Vehicle API".equals(source)) {
                localizedSource = "Vehicle API";
            } else if ("Phone GPS".equals(source)) {
                localizedSource = "Phone GPS";
            } else if ("Background Fetch".equals(source)) {
                localizedSource = "Background Fetch";
            }
            binding.tvLastGpsSource.setText(localizedSource);

            // If live GPS is currently invalid/loading, enable maps button with last saved location
            double liveLat = 0.0;
            double liveLng = 0.0;
            try {
                liveLat = Double.parseDouble(binding.tvGpsLatitude.getText().toString());
                liveLng = Double.parseDouble(binding.tvGpsLongitude.getText().toString());
            } catch (NumberFormatException ignored) {}

            boolean isLiveValid = (Math.abs(liveLat) >= 0.1 || Math.abs(liveLng) >= 0.1);
            if (!isLiveValid) {
                binding.btnOpenMaps.setEnabled(true);
                binding.btnOpenMaps.setText(getString(R.string.btn_open_last_saved_in_google_maps));
                setupOpenMapsButton(lat, lng);
            }
        } else {
            binding.tvLastGpsLatitude.setText("--");
            binding.tvLastGpsLongitude.setText("--");
            binding.tvLastGpsUpdated.setText("--");
            binding.tvLastGpsSource.setText("--");
        }
    }

    private static final int LOCATION_PERMISSION_REQUEST_CODE = 9928;
    private static final int BACKGROUND_LOCATION_PERMISSION_REQUEST_CODE = 9929;

    private void setupGeofencing() {
        binding.cbGeofencing.setOnCheckedChangeListener(null);
        binding.cbGeofencing.setChecked(storageManager.isGeofencingEnabled());
        binding.cbGeofencing.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                if (hasForegroundLocationPermission()) {
                    if (hasBackgroundLocationPermission()) {
                        storageManager.setGeofencingEnabled(true);
                        restartServiceIfRunning();
                    } else {
                        showBackgroundLocationDialog();
                    }
                } else {
                    requestForegroundLocation();
                }
            } else {
                storageManager.setGeofencingEnabled(false);
                restartServiceIfRunning();
            }
        });
    }

    private boolean hasForegroundLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) 
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasBackgroundLocationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) 
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private void requestForegroundLocation() {
        ActivityCompat.requestPermissions(
            this,
            new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION},
            LOCATION_PERMISSION_REQUEST_CODE
        );
    }

    private void showBackgroundLocationDialog() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.bg_location_dialog_title)
            .setMessage(R.string.bg_location_dialog_desc)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> requestBackgroundLocation())
            .setNegativeButton(android.R.string.cancel, (dialog, which) -> {
                Toast.makeText(MainActivity.this, R.string.toast_location_permission_denied, Toast.LENGTH_LONG).show();
                setupGeofencing();
            })
            .setCancelable(false)
            .show();
    }

    private void requestBackgroundLocation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION},
                BACKGROUND_LOCATION_PERMISSION_REQUEST_CODE
            );
        }
    }

    private void restartServiceIfRunning() {
        if (storageManager.isServiceEnabled()) {
            Intent serviceIntent = new Intent(this, AutoLockForegroundService.class);
            stopService(serviceIntent);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (!hasBackgroundLocationPermission()) {
                    showBackgroundLocationDialog();
                } else {
                    storageManager.setGeofencingEnabled(true);
                    setupGeofencing();
                    restartServiceIfRunning();
                }
            } else {
                Toast.makeText(this, R.string.toast_location_permission_denied, Toast.LENGTH_LONG).show();
                storageManager.setGeofencingEnabled(false);
                setupGeofencing();
            }
        } else if (requestCode == BACKGROUND_LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                storageManager.setGeofencingEnabled(true);
                setupGeofencing();
                restartServiceIfRunning();
            } else {
                Toast.makeText(this, R.string.toast_location_permission_denied, Toast.LENGTH_LONG).show();
                storageManager.setGeofencingEnabled(false);
                setupGeofencing();
            }
        }
    }

    private void updateBluetoothWarningUI(boolean isEnabled) {
        if (!isEnabled && storageManager.isServiceEnabled()) {
            binding.tvServiceDesc.setText(getString(R.string.bt_disabled_warning));
            binding.tvServiceDesc.setTextColor(ContextCompat.getColor(this, R.color.action_lock));
        } else {
            binding.tvServiceDesc.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            if (storageManager.isServiceEnabled()) {
                AutoLockForegroundService.ServiceStateSnapshot state = AutoLockForegroundService.getCurrentState();
                if (state.isRunning) {
                    binding.tvServiceDesc.setText(getString(R.string.service_monitoring, (state.targetDeviceName != null ? state.targetDeviceName : "Unknown")));
                } else {
                    binding.tvServiceDesc.setText(getString(R.string.service_active));
                }
            } else {
                binding.tvServiceDesc.setText(getString(R.string.service_inactive));
            }
        }
    }

    private void setupVehicleSwitcher() {
        String vinsStr = storageManager.getVins();
        if (vinsStr == null || vinsStr.isEmpty()) {
            binding.layoutVehicleCard.setVisibility(View.GONE);
            return;
        }

        String[] vins = vinsStr.split(",");
        if (vins.length <= 1) {
            binding.layoutVehicleCard.setVisibility(View.GONE);
            return;
        }

        binding.layoutVehicleCard.setVisibility(View.VISIBLE);

        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, vins);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spSelectedVin.setAdapter(adapter);

        String selectedVin = storageManager.getSelectedVin();
        int selectedIndex = 0;
        for (int i = 0; i < vins.length; i++) {
            if (vins[i].equals(selectedVin)) {
                selectedIndex = i;
                break;
            }
        }
        binding.spSelectedVin.setSelection(selectedIndex);

        binding.spSelectedVin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String oldVin = storageManager.getSelectedVin();
                String newVin = vins[position];
                if (!newVin.equals(oldVin)) {
                    storageManager.setSelectedVin(newVin);
                    Toast.makeText(MainActivity.this, "Active vehicle switched to: " + newVin, Toast.LENGTH_SHORT).show();
                    
                    restartServiceIfRunning();
                    fetchGpsInfo();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }
}
