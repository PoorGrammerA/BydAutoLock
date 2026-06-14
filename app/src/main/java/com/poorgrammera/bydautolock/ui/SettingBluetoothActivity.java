package com.poorgrammera.bydautolock.ui;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.poorgrammera.bydautolock.BydAutoLockApplication;
import com.poorgrammera.bydautolock.R;
import com.poorgrammera.bydautolock.databinding.ActivitySettingBluetoothBinding;
import com.poorgrammera.bydautolock.storage.StorageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SettingBluetoothActivity extends AppCompatActivity {

    private static final int PERMISSION_REQUEST_CODE = 101;
    
    private ActivitySettingBluetoothBinding binding;
    private StorageManager storageManager;
    
    private BluetoothAdapter bluetoothAdapter;
    private DeviceAdapter deviceAdapter;
    private boolean isScanning = false;
    
    private final Map<String, DeviceAdapter.BleDevice> discoveredDevices = new HashMap<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean isUpdateScheduled = false;

    private final Runnable updateListRunnable = new Runnable() {
        @Override
        public void run() {
            List<DeviceAdapter.BleDevice> sortedList;
            synchronized (discoveredDevices) {
                sortedList = new ArrayList<>(discoveredDevices.values());
            }
            Collections.sort(sortedList, (d1, d2) -> Integer.compare(d2.rssi, d1.rssi));
            deviceAdapter.updateDevices(sortedList);
            isUpdateScheduled = false;
        }
    };

    private final ScanCallback generalScanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            try {
                String mac = result.getDevice().getAddress();
                String name = null;
                if (ActivityCompat.checkSelfPermission(SettingBluetoothActivity.this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    name = result.getDevice().getName();
                }
                if (name == null) name = result.getScanRecord() != null ? result.getScanRecord().getDeviceName() : null;
                if (name == null) name = getString(R.string.unspecified_device);
                
                DeviceAdapter.BleDevice device = new DeviceAdapter.BleDevice(mac, name, result.getRssi());
                
                synchronized (discoveredDevices) {
                    discoveredDevices.put(mac, device);
                }
                
                if (!isUpdateScheduled) {
                    isUpdateScheduled = true;
                    mainHandler.postDelayed(updateListRunnable, 800); // Throttled update to avoid click drops
                }
            } catch (SecurityException e) {
                e.printStackTrace();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingBluetoothBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        storageManager = ((BydAutoLockApplication) getApplication()).getStorageManager();
        
        if (!storageManager.hasCredentials()) {
            Toast.makeText(this, getString(R.string.toast_login_required), Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, SettingAuthActivity.class));
            finish();
            return;
        }

        BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (bluetoothManager != null) {
            bluetoothAdapter = bluetoothManager.getAdapter();
        }

        setupVinSelector();
        setupDeviceList();
        updateActiveDeviceUI();

        binding.btnScanToggle.setOnClickListener(v -> toggleScanning());
        binding.btnNextThreshold.setOnClickListener(v -> navigateToThresholdSettings());
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateActiveDeviceUI();
    }

    private void setupVinSelector() {
        String vinsRaw = storageManager.getVins();
        if (vinsRaw == null || vinsRaw.isEmpty()) return;

        String[] vins = vinsRaw.split(",");
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, vins);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spVinSelector.setAdapter(adapter);

        String currentSelected = storageManager.getSelectedVin();
        if (currentSelected != null) {
            for (int i = 0; i < vins.length; i++) {
                if (currentSelected.equals(vins[i])) {
                    binding.spVinSelector.setSelection(i);
                    break;
                }
            }
        }

        binding.spVinSelector.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                storageManager.setSelectedVin(vins[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void setupDeviceList() {
        deviceAdapter = new DeviceAdapter(device -> {
            stopScanning();
            storageManager.setDeviceMac(device.mac);
            storageManager.setDeviceName(device.name);
            updateActiveDeviceUI();
            binding.tvScanHeader.setVisibility(View.GONE);
            binding.rvBleDevices.setVisibility(View.GONE);
            Toast.makeText(this, getString(R.string.toast_selected_device, device.name), Toast.LENGTH_SHORT).show();
        });
        binding.rvBleDevices.setLayoutManager(new LinearLayoutManager(this));
        binding.rvBleDevices.setAdapter(deviceAdapter);
    }

    private void updateActiveDeviceUI() {
        String name = storageManager.getDeviceName();
        String mac = storageManager.getDeviceMac();
        if (mac != null && !mac.isEmpty()) {
            binding.tvActiveDeviceInfo.setText(String.format("%s (%s)", name != null ? name : "Unknown", mac));
            binding.btnNextThreshold.setEnabled(true);
            binding.btnNextThreshold.setAlpha(1.0f);
        } else {
            binding.tvActiveDeviceInfo.setText(getString(R.string.no_device_selected));
            binding.btnNextThreshold.setEnabled(false);
            binding.btnNextThreshold.setAlpha(0.5f);
        }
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
                toggleScanning();
            } else {
                Toast.makeText(this, getString(R.string.toast_permissions_required), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void toggleScanning() {
        if (isScanning) {
            stopScanning();
        } else {
            if (checkPermissions()) {
                startScanning();
            }
        }
    }

    private void startScanning() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            Toast.makeText(this, getString(R.string.toast_enable_bluetooth), Toast.LENGTH_SHORT).show();
            return;
        }
        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
        if (scanner == null) {
            Toast.makeText(this, getString(R.string.toast_scanner_unavailable), Toast.LENGTH_SHORT).show();
            return;
        }

        discoveredDevices.clear();
        deviceAdapter.updateDevices(new ArrayList<>());
        binding.tvScanHeader.setVisibility(View.VISIBLE);
        binding.rvBleDevices.setVisibility(View.VISIBLE);
        binding.btnScanToggle.setText(getString(R.string.btn_stop_scan_ble));
        isScanning = true;

        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();

        try {
            scanner.startScan(null, settings, generalScanCallback);
        } catch (SecurityException e) {
            e.printStackTrace();
        }
    }

    private void stopScanning() {
        if (isScanning) {
            if (bluetoothAdapter != null && bluetoothAdapter.isEnabled()) {
                BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
                if (scanner != null) {
                    try {
                        scanner.stopScan(generalScanCallback);
                    } catch (SecurityException e) {
                        e.printStackTrace();
                    }
                }
            }
            binding.btnScanToggle.setText(getString(R.string.btn_scan_ble));
            isScanning = false;
        }
    }

    private void navigateToThresholdSettings() {
        String mac = storageManager.getDeviceMac();
        if (mac == null || mac.isEmpty()) {
            Toast.makeText(this, getString(R.string.toast_select_device_required), Toast.LENGTH_SHORT).show();
            return;
        }
        stopScanning();
        startActivity(new Intent(this, SettingThresholdActivity.class));
    }

    @Override
    protected void onPause() {
        stopScanning();
        mainHandler.removeCallbacks(updateListRunnable);
        isUpdateScheduled = false;
        super.onPause();
    }
}
