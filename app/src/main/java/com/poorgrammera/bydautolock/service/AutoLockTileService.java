package com.poorgrammera.bydautolock.service;

import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import com.poorgrammera.bydautolock.storage.StorageManager;

public class AutoLockTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        StorageManager storageManager = new StorageManager(this);
        updateTileState(storageManager.isServiceEnabled());
    }

    @Override
    public void onClick() {
        super.onClick();
        StorageManager storageManager = new StorageManager(this);
        boolean isEnabled = !storageManager.isServiceEnabled();
        storageManager.setServiceEnabled(isEnabled);

        Intent serviceIntent = new Intent(this, AutoLockForegroundService.class);
        if (isEnabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
        } else {
            stopService(serviceIntent);
        }
        updateTileState(isEnabled);
    }

    private void updateTileState(boolean active) {
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            tile.updateTile();
        }
    }
}
