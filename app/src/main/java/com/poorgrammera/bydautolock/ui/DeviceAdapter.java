package com.poorgrammera.bydautolock.ui;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.poorgrammera.bydautolock.databinding.ItemBluetoothDeviceBinding;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class DeviceAdapter extends RecyclerView.Adapter<DeviceAdapter.ViewHolder> {

    public static class BleDevice {
        public final String mac;
        public final String name;
        public final int rssi;

        public BleDevice(String mac, String name, int rssi) {
            this.mac = mac;
            this.name = name;
            this.rssi = rssi;
        }
    }

    public interface OnDeviceClickListener {
        void onDeviceClick(BleDevice device);
    }

    private final List<BleDevice> devices = new ArrayList<>();
    private final OnDeviceClickListener listener;

    public DeviceAdapter(OnDeviceClickListener listener) {
        this.listener = listener;
    }

    public void updateDevices(List<BleDevice> newDevices) {
        devices.clear();
        devices.addAll(newDevices);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemBluetoothDeviceBinding binding = ItemBluetoothDeviceBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        BleDevice device = devices.get(position);
        holder.binding.tvDeviceName.setText(device.name != null && !device.name.isEmpty() ? device.name : "Unknown Device");
        holder.binding.tvDeviceMac.setText(device.mac);
        holder.binding.tvDeviceRssi.setText(String.format(Locale.getDefault(), "%d dBm", device.rssi));
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onDeviceClick(device);
            }
        });
    }

    @Override
    public int getItemCount() {
        return devices.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemBluetoothDeviceBinding binding;

        ViewHolder(ItemBluetoothDeviceBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
