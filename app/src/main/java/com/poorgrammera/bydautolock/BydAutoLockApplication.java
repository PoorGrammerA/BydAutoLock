package com.poorgrammera.bydautolock;

import android.app.Application;
import android.util.Log;
import com.poorgrammera.bydautolock.bydapi.BydConfig;
import com.poorgrammera.bydautolock.bydapi.BydServiceHolder;
import com.poorgrammera.bydautolock.bydapi.BydVehicleService;
import com.poorgrammera.bydautolock.storage.StorageManager;

public class BydAutoLockApplication extends Application {

    private static final String TAG = "BydAutoLockApp";
    private StorageManager storageManager;

    public StorageManager getStorageManager() {
        return storageManager;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        com.poorgrammera.bydautolock.log.LogManager.init(this);
        storageManager = new StorageManager(this);

        // Initialize BYD API configuration with the saved region
        BydConfig config;
        if ("EU".equals(storageManager.getRegion())) {
            config = BydConfig.europe();
        } else {
            config = BydConfig.korea();
        }
        BydServiceHolder.init(config);

        // Load credentials and tokens if present
        if (storageManager.hasCredentials()) {
            String user = storageManager.getUsername();
            String pwd = storageManager.getPassword();
            String pin = storageManager.getPin();
            if (user != null && pwd != null && pin != null) {
                BydServiceHolder.setCredentials(user, pwd);
                BydServiceHolder.setControlPin(pin);

                // Restore session tokens in BydVehicleService
                BydVehicleService service = BydServiceHolder.getInstance();
                service.setUserId(storageManager.getUserId());
                service.setSignToken(storageManager.getSignToken());
                service.setEncryToken(storageManager.getEncryToken());
                Log.d(TAG, "Restored BYD service tokens on startup.");
            }
        }
    }
}
