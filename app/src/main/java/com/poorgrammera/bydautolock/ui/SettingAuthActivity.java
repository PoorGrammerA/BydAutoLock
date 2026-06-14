package com.poorgrammera.bydautolock.ui;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.poorgrammera.bydautolock.BydAutoLockApplication;
import com.poorgrammera.bydautolock.R;
import com.poorgrammera.bydautolock.bydapi.BydApiCallback;
import com.poorgrammera.bydautolock.bydapi.BydConfig;
import com.poorgrammera.bydautolock.bydapi.BydServiceHolder;
import com.poorgrammera.bydautolock.bydapi.BydVehicleService;
import com.poorgrammera.bydautolock.databinding.ActivitySettingAuthBinding;
import com.poorgrammera.bydautolock.storage.StorageManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class SettingAuthActivity extends AppCompatActivity {

    private static final String TAG = "SettingAuthActivity";
    private ActivitySettingAuthBinding binding;
    private StorageManager storageManager;
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingAuthBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        storageManager = ((BydAutoLockApplication) getApplication()).getStorageManager();

        setupRegionSpinner();
        loadSavedConfig();

        binding.btnTestConnection.setOnClickListener(v -> testConnectionAndSave());
    }

    private final String[] regionLabels = {
        "South Korea (KR)", "Europe (EU)", "Japan (JP)", "Singapore (SG)", 
        "Australia (AU)", "Brazil (BR)", "Mexico (MX)", "Norway (NO)", 
        "Uzbekistan (UZ)", "Kazakhstan (KZ)", "India (IN)", "Indonesia (ID)", 
        "Vietnam (VN)", "Saudi Arabia (SA)", "Oman (OM)"
    };

    private final String[] regionCodes = {
        "KR", "EU", "JP", "SG", "AU", "BR", "MX", "NO", "UZ", "KZ", "IN", "ID", "VN", "SA", "OM"
    };

    private void setupRegionSpinner() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, regionLabels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spRegion.setAdapter(adapter);

        String savedRegion = storageManager.getRegion();
        int selectionIndex = 0;
        for (int i = 0; i < regionCodes.length; i++) {
            if (regionCodes[i].equals(savedRegion)) {
                selectionIndex = i;
                break;
            }
        }
        binding.spRegion.setSelection(selectionIndex);
    }

    private void loadSavedConfig() {
        binding.etUsername.setText(storageManager.getUsername());
        binding.etPassword.setText(storageManager.getPassword());
        binding.etPin.setText(storageManager.getPin());
    }

    private void logToConsole(String message) {
        Log.d(TAG, message);
        runOnUiThread(() -> {
            String timestamp = timeFormat.format(new Date());
            String currentText = binding.tvConsoleText.getText().toString();
            String newText = currentText + "\n[" + timestamp + "] " + message;
            binding.tvConsoleText.setText(newText);
            binding.svConsole.post(() -> binding.svConsole.fullScroll(View.FOCUS_DOWN));
        });
    }

    private void testConnectionAndSave() {
        String username = binding.etUsername.getText().toString().trim();
        String password = binding.etPassword.getText().toString().trim();
        String pin = binding.etPin.getText().toString().trim();
        
        int selectedPosition = binding.spRegion.getSelectedItemPosition();
        String region = (selectedPosition >= 0 && selectedPosition < regionCodes.length) ? regionCodes[selectedPosition] : "KR";

        if (username.isEmpty() || password.isEmpty() || pin.length() != 6) {
            Toast.makeText(this, getString(R.string.toast_pin_required), Toast.LENGTH_SHORT).show();
            return;
        }

        binding.layoutProgressOverlay.setVisibility(View.VISIBLE);
        binding.tvConsoleText.setText(getString(R.string.status_starting_test));
        logToConsole(getString(R.string.log_configuring_region, region));

        // Re-init BYD service holder with new config
        BydConfig config = BydConfig.fromRegion(region);
        BydServiceHolder.init(config);
        BydServiceHolder.setCredentials(username, password);
        BydServiceHolder.setControlPin(pin);

        BydVehicleService service = BydServiceHolder.getInstance();
        logToConsole(getString(R.string.log_authenticating, username));

        service.login(username, password, new BydApiCallback<>() {
            @Override
            public void onSuccess(String userId) {
                logToConsole(getString(R.string.log_login_success, userId));
                logToConsole(getString(R.string.log_fetching_vins));

                service.fetchVehicleList(new BydApiCallback<>() {
                    @Override
                    public void onSuccess(List<String> vins) {
                        runOnUiThread(() -> {
                            binding.layoutProgressOverlay.setVisibility(View.GONE);
                            if (vins == null || vins.isEmpty()) {
                                logToConsole(getString(R.string.log_no_vehicles_warning));
                                Toast.makeText(SettingAuthActivity.this, getString(R.string.toast_no_vehicles), Toast.LENGTH_LONG).show();
                                return;
                            }

                            logToConsole(getString(R.string.log_vins_found, vins.size(), vins.toString()));
                            
                            // Save configurations
                            storageManager.setUsername(username);
                            storageManager.setPassword(password);
                            storageManager.setPin(pin);
                            storageManager.setRegion(region);
                            storageManager.setUserId(userId);
                            storageManager.setSignToken(service.getSignToken());
                            storageManager.setEncryToken(service.getEncryToken());

                            StringBuilder sb = new StringBuilder();
                            for (int i = 0; i < vins.size(); i++) {
                                sb.append(vins.get(i));
                                if (i < vins.size() - 1) sb.append(",");
                            }
                            storageManager.setVins(sb.toString());
                            
                            // Set default selected VIN if not set or invalid
                            String currentSelected = storageManager.getSelectedVin();
                            if (currentSelected == null || !vins.contains(currentSelected)) {
                                storageManager.setSelectedVin(vins.get(0));
                            }

                            storageManager.setHasCredentials(true);
                            logToConsole(getString(R.string.log_save_success));
                            
                            Toast.makeText(SettingAuthActivity.this, getString(R.string.toast_connection_verified), Toast.LENGTH_SHORT).show();
                            
                            // Advance to Bluetooth calibration screen
                            Intent intent = new Intent(SettingAuthActivity.this, SettingBluetoothActivity.class);
                            startActivity(intent);
                            finish();
                        });
                    }

                    @Override
                    public void onError(String msg, Exception e) {
                        runOnUiThread(() -> {
                            binding.layoutProgressOverlay.setVisibility(View.GONE);
                            String errorDetails = msg != null ? msg : (e != null ? e.getMessage() : "Unknown error");
                            Log.e(TAG, "Fetch vehicle list failed", e);
                            logToConsole(getString(R.string.log_fetch_failed, errorDetails));
                            Toast.makeText(SettingAuthActivity.this, getString(R.string.toast_fetch_vins_failed), Toast.LENGTH_SHORT).show();
                        });
                    }
                });
            }

            @Override
            public void onError(String msg, Exception e) {
                runOnUiThread(() -> {
                    binding.layoutProgressOverlay.setVisibility(View.GONE);
                    String errorDetails = msg != null ? msg : (e != null ? e.getMessage() : "Invalid email or password");
                    Log.e(TAG, "Authentication failed", e);
                    logToConsole(getString(R.string.log_auth_failed, errorDetails));
                    Toast.makeText(SettingAuthActivity.this, getString(R.string.toast_auth_failed), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }
}
