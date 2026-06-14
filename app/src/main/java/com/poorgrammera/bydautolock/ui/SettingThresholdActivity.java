package com.poorgrammera.bydautolock.ui;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;
import android.view.View;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.poorgrammera.bydautolock.BydAutoLockApplication;
import com.poorgrammera.bydautolock.R;
import com.poorgrammera.bydautolock.MainActivity;
import com.poorgrammera.bydautolock.databinding.ActivitySettingThresholdBinding;
import com.poorgrammera.bydautolock.service.AutoLockForegroundService;
import com.poorgrammera.bydautolock.storage.StorageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class SettingThresholdActivity extends AppCompatActivity {

    private static final String TAG = "SettingThresholdAct";
    private static final int PERMISSION_REQUEST_CODE = 102;

    private ActivitySettingThresholdBinding binding;
    private StorageManager storageManager;

    private BluetoothAdapter bluetoothAdapter;
    private boolean isCalibrating = false;
    private boolean isDelaying = false;
    private int calibrationCountdown = 5;
    private int delayCountdown = 5;
    private final List<Integer> calibrationRssiSamples = new ArrayList<>();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int currentWizardStep = 1; // 1 = Unlock Measurement, 2 = Lock Measurement
    private int tempUnlockRssi = -70;
    private int tempLockRssi = -85;

    private final ScanCallback liveScanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            int rssi = result.getRssi();
            runOnUiThread(() -> {
                binding.tvLiveRssi.setText(String.format(Locale.getDefault(), "%d dBm", rssi));
            });
            if (isCalibrating && !isDelaying) {
                calibrationRssiSamples.add(rssi);
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            Log.e(TAG, "Live BLE Scan failed with code: " + errorCode);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingThresholdBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        storageManager = ((BydAutoLockApplication) getApplication()).getStorageManager();

        if (!storageManager.hasCredentials()) {
            Toast.makeText(this, getString(R.string.toast_login_required), Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, SettingAuthActivity.class));
            finish();
            return;
        }

        String targetMac = storageManager.getDeviceMac();
        if (targetMac == null || targetMac.isEmpty()) {
            Toast.makeText(this, getString(R.string.toast_select_device_required), Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, SettingBluetoothActivity.class));
            finish();
            return;
        }

        BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (bluetoothManager != null) {
            bluetoothAdapter = bluetoothManager.getAdapter();
        }

        tempUnlockRssi = storageManager.getUnlockRssi();
        tempLockRssi = storageManager.getLockRssi();

        updateDeviceInfoUI();

        binding.btnMeasureProximity.setOnClickListener(v -> startCalibrationProcess());
        binding.btnStepConfirm.setOnClickListener(v -> confirmStep());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkPermissions()) {
            startLiveScan();
        }
    }

    @Override
    protected void onPause() {
        stopLiveScan();
        isCalibrating = false;
        isDelaying = false;
        mainHandler.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private void updateDeviceInfoUI() {
        String name = storageManager.getDeviceName();
        String mac = storageManager.getDeviceMac();
        binding.tvThresholdDeviceInfo.setText(String.format("%s (%s)", name != null ? name : "Unknown", mac));
    }

    private boolean checkPermissions() {
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_SCAN);
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }

        List<String> missingPermissions = new ArrayList<>();
        for (String permission : permissions) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                missingPermissions.add(permission);
            }
        }

        if (!missingPermissions.isEmpty()) {
            ActivityCompat.requestPermissions(this, missingPermissions.toArray(new String[0]), PERMISSION_REQUEST_CODE);
            return false;
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            boolean allGranted = true;
            for (int res : grantResults) {
                if (res != PackageManager.PERMISSION_GRANTED) allGranted = false;
            }
            if (allGranted) {
                startLiveScan();
            } else {
                Toast.makeText(this, getString(R.string.toast_permissions_required), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void startLiveScan() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            Toast.makeText(this, getString(R.string.toast_enable_bluetooth), Toast.LENGTH_SHORT).show();
            return;
        }
        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
        if (scanner == null) return;

        String targetMac = storageManager.getDeviceMac();
        List<ScanFilter> filters = Collections.singletonList(
                new ScanFilter.Builder().setDeviceAddress(targetMac).build()
        );
        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();

        try {
            scanner.startScan(filters, settings, liveScanCallback);
            Log.d(TAG, "Started live signal scan for: " + targetMac);
        } catch (SecurityException e) {
            e.printStackTrace();
        }
    }

    private void stopLiveScan() {
        if (bluetoothAdapter != null && bluetoothAdapter.isEnabled()) {
            BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
            if (scanner != null) {
                try {
                    scanner.stopScan(liveScanCallback);
                    Log.d(TAG, "Stopped live signal scan");
                } catch (SecurityException e) {
                    e.printStackTrace();
                }
            }
        }
    }

    private void startCalibrationProcess() {
        if (!checkPermissions()) return;
        if (isCalibrating) return;

        if (binding.cbDelayedMeasurement.isChecked()) {
            startDelayedCountdown();
        } else {
            startCalibration();
        }
    }

    private void startDelayedCountdown() {
        isCalibrating = true;
        isDelaying = true;
        delayCountdown = 5;

        binding.btnMeasureProximity.setVisibility(View.GONE);
        binding.cbDelayedMeasurement.setVisibility(View.GONE);
        binding.layoutResultTuning.setVisibility(View.GONE);
        binding.layoutCalibrationWizard.setVisibility(View.VISIBLE);
        
        binding.pbCalibrationProgress.setMax(5);
        binding.pbCalibrationProgress.setProgress(0);
        binding.tvCalibrationWizardTitle.setText(getString(R.string.measuring_delay_countdown, delayCountdown));
        
        scheduleDelayStep();
    }

    private void scheduleDelayStep() {
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isDelaying) return;

                delayCountdown--;
                binding.pbCalibrationProgress.setProgress(5 - delayCountdown);
                binding.tvCalibrationWizardTitle.setText(getString(R.string.measuring_delay_countdown, delayCountdown));

                if (delayCountdown > 0) {
                    mainHandler.postDelayed(this, 1000);
                } else {
                    isDelaying = false;
                    startCalibration();
                }
            }
        }, 1000);
    }

    private void startCalibration() {
        isCalibrating = true;
        isDelaying = false;
        calibrationRssiSamples.clear();
        calibrationCountdown = 5;

        vibrate(1); // 1 short vibration for measurement start

        binding.btnMeasureProximity.setVisibility(View.GONE);
        binding.cbDelayedMeasurement.setVisibility(View.GONE);
        binding.layoutResultTuning.setVisibility(View.GONE);
        binding.layoutCalibrationWizard.setVisibility(View.VISIBLE);
        binding.pbCalibrationProgress.setMax(5);
        binding.pbCalibrationProgress.setProgress(0);
        binding.tvCalibrationWizardTitle.setText(getString(R.string.measuring_progress_title));

        scheduleCalibrationStep();
    }

    private void scheduleCalibrationStep() {
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isCalibrating || isDelaying) return;

                calibrationCountdown--;
                binding.pbCalibrationProgress.setProgress(5 - calibrationCountdown);
                binding.tvCalibrationWizardTitle.setText(
                        getString(R.string.measuring_progress_countdown, calibrationCountdown)
                );

                if (calibrationCountdown > 0) {
                    mainHandler.postDelayed(this, 1000);
                } else {
                    vibrate(2); // 2 short vibrations for measurement complete
                    finishCalibration();
                }
            }
        }, 1000);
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

    private void finishCalibration() {
        isCalibrating = false;
        binding.layoutCalibrationWizard.setVisibility(View.GONE);

        if (calibrationRssiSamples.isEmpty()) {
            Toast.makeText(this, getString(R.string.toast_calibration_failed), Toast.LENGTH_LONG).show();
            binding.btnMeasureProximity.setVisibility(View.VISIBLE);
            return;
        }

        double sum = 0;
        for (int sample : calibrationRssiSamples) {
            sum += sample;
        }
        int avgRssi = (int) Math.round(sum / calibrationRssiSamples.size());

        // Ensure avgRssi stays within [-100, -30]
        if (avgRssi < -100) avgRssi = -100;
        if (avgRssi > -30) avgRssi = -30;

        // Set average RSSI as the calibrated base
        binding.layoutResultTuning.setVisibility(View.VISIBLE);
        binding.tvCalibratedResult.setText(getString(R.string.measured_average_result, avgRssi));

        // Setup SeekBar range (-100 to -30, Seekbar 0 to 70)
        binding.sbThreshold.setMax(70);
        binding.sbThreshold.setProgress(avgRssi + 100);
        binding.tvThresholdVal.setText(String.format(Locale.getDefault(), "%d dBm", avgRssi));

        if (currentWizardStep == 1) {
            tempUnlockRssi = avgRssi;
            binding.tvTuningLabel.setText(getString(R.string.unlock_sensitivity_label));
            binding.btnStepConfirm.setText(getString(R.string.btn_confirm_step_1));
        } else {
            tempLockRssi = avgRssi;
            binding.tvTuningLabel.setText(getString(R.string.lock_sensitivity_label));
            binding.btnStepConfirm.setText(getString(R.string.btn_confirm_step_2));
            validateHysteresis(tempUnlockRssi, tempLockRssi);
        }

        binding.sbThreshold.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int dbm = progress - 100;
                binding.tvThresholdVal.setText(String.format(Locale.getDefault(), "%d dBm", dbm));
                if (currentWizardStep == 1) {
                    tempUnlockRssi = dbm;
                } else {
                    tempLockRssi = dbm;
                    validateHysteresis(tempUnlockRssi, tempLockRssi);
                }
            }
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }

    private void validateHysteresis(int unlockVal, int lockVal) {
        if (unlockVal <= lockVal + 5) {
            binding.tvHysteresisWarning.setVisibility(View.VISIBLE);
        } else {
            binding.tvHysteresisWarning.setVisibility(View.GONE);
        }
    }

    private void confirmStep() {
        if (currentWizardStep == 1) {
            currentWizardStep = 2;
            runOnUiThread(() -> {
                binding.tvStepIndicator.setText(getString(R.string.step_indicator_2));
                binding.tvWizardTitle.setText(getString(R.string.wizard_title_lock));
                binding.tvWizardDescription.setText(getString(R.string.wizard_desc_lock));
                binding.btnMeasureProximity.setText(getString(R.string.btn_start_measurement));
                binding.btnMeasureProximity.setVisibility(View.VISIBLE);
                binding.cbDelayedMeasurement.setVisibility(View.VISIBLE);
                binding.cbDelayedMeasurement.setChecked(false);
                binding.layoutResultTuning.setVisibility(View.GONE);
            });
        } else {
            if (tempUnlockRssi <= tempLockRssi + 5) {
                Toast.makeText(this, getString(R.string.toast_save_blocked), Toast.LENGTH_LONG).show();
                return;
            }

            // Save configurations
            storageManager.setUnlockRssi(tempUnlockRssi);
            storageManager.setLockRssi(tempLockRssi);

            Toast.makeText(this, getString(R.string.toast_save_success), Toast.LENGTH_SHORT).show();

            if (storageManager.isServiceEnabled()) {
                Intent serviceIntent = new Intent(this, AutoLockForegroundService.class);
                stopService(serviceIntent);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent);
                } else {
                    startService(serviceIntent);
                }
            }

            startActivity(new Intent(this, MainActivity.class));
            finish();
        }
    }
}
