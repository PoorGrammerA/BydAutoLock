package com.poorgrammera.bydautolock.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.poorgrammera.bydautolock.R;
import com.poorgrammera.bydautolock.databinding.ActivityLogBinding;
import com.poorgrammera.bydautolock.databinding.ItemLogBinding;
import com.poorgrammera.bydautolock.log.LogDatabaseHelper;
import com.poorgrammera.bydautolock.log.LogEntry;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LogActivity extends AppCompatActivity {

    private ActivityLogBinding binding;
    private LogAdapter adapter;
    private final List<LogEntry> allLogs = new ArrayList<>();
    private final List<LogEntry> filteredLogs = new ArrayList<>();
    
    private String currentSearchQuery = "";
    private String currentFilterTag = "ALL"; // "ALL", "SERVICE", "GEOFENCE", "BLE", "API"

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLogBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupToolbar();
        setupFilters();
        setupRecyclerView();
        setupSearch();

        loadLogs();
    }

    private void setupToolbar() {
        binding.btnLogBack.setOnClickListener(v -> finish());
        
        binding.btnLogCopy.setOnClickListener(v -> {
            copyLogsToClipboard();
        });

        binding.btnLogClear.setOnClickListener(v -> {
            showClearConfirmationDialog();
        });
    }

    private void setupFilters() {
        binding.cgFilterTags.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            
            int checkedId = checkedIds.get(0);
            if (checkedId == R.id.chip_filter_all) {
                currentFilterTag = "ALL";
            } else if (checkedId == R.id.chip_filter_service) {
                currentFilterTag = "SERVICE";
            } else if (checkedId == R.id.chip_filter_geofence) {
                currentFilterTag = "GEOFENCE";
            } else if (checkedId == R.id.chip_filter_ble) {
                currentFilterTag = "BLE";
            } else if (checkedId == R.id.chip_filter_api) {
                currentFilterTag = "API";
            }
            applyFilters();
        });
    }

    private void setupSearch() {
        binding.etSearchLogs.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentSearchQuery = s.toString().trim().toLowerCase();
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    private void setupRecyclerView() {
        adapter = new LogAdapter();
        binding.rvSystemLogs.setLayoutManager(new LinearLayoutManager(this));
        binding.rvSystemLogs.setAdapter(adapter);
    }

    private void loadLogs() {
        executor.execute(() -> {
            List<LogEntry> logs = LogDatabaseHelper.getInstance(this).getAllLogs();
            runOnUiThread(() -> {
                allLogs.clear();
                allLogs.addAll(logs);
                applyFilters();
            });
        });
    }

    private void applyFilters() {
        filteredLogs.clear();
        for (LogEntry log : allLogs) {
            boolean matchesSearch = currentSearchQuery.isEmpty() ||
                    log.getMessage().toLowerCase().contains(currentSearchQuery) ||
                    log.getTag().toLowerCase().contains(currentSearchQuery);

            boolean matchesTag = false;
            if ("ALL".equals(currentFilterTag)) {
                matchesTag = true;
            } else {
                String normalizedTag = log.getTag().toUpperCase();
                if ("SERVICE".equals(currentFilterTag)) {
                    matchesTag = normalizedTag.contains("SERVICE");
                } else if ("GEOFENCE".equals(currentFilterTag)) {
                    matchesTag = normalizedTag.contains("GEOFENCE") || normalizedTag.contains("RECEIVER");
                } else if ("BLE".equals(currentFilterTag)) {
                    matchesTag = normalizedTag.contains("BLE") || normalizedTag.contains("SCAN") || normalizedTag.contains("RSSI") || normalizedTag.contains("BLUETOOTH");
                } else if ("API".equals(currentFilterTag)) {
                    matchesTag = normalizedTag.contains("API") || normalizedTag.contains("ACTION") || normalizedTag.contains("LOCK") || normalizedTag.contains("UNLOCK") || normalizedTag.contains("CLIMATE");
                }
            }

            if (matchesSearch && matchesTag) {
                filteredLogs.add(log);
            }
        }

        adapter.notifyDataSetChanged();
        
        if (filteredLogs.isEmpty()) {
            binding.tvEmptyLogs.setVisibility(View.VISIBLE);
            binding.rvSystemLogs.setVisibility(View.GONE);
        } else {
            binding.tvEmptyLogs.setVisibility(View.GONE);
            binding.rvSystemLogs.setVisibility(View.VISIBLE);
        }
    }

    private void copyLogsToClipboard() {
        if (filteredLogs.isEmpty()) {
            Toast.makeText(this, "No logs to copy.", Toast.LENGTH_SHORT).show();
            return;
        }

        StringBuilder sb = new StringBuilder();
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault());
        for (LogEntry log : filteredLogs) {
            String timeStr = df.format(new Date(log.getTimestamp()));
            sb.append(String.format("[%s] [%s] %s\n", timeStr, log.getTag(), log.getMessage()));
        }

        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            ClipData clip = ClipData.newPlainText("AutoLock Debug Logs", sb.toString());
            clipboard.setPrimaryClip(clip);
            Toast.makeText(this, getString(R.string.logs_copied_toast), Toast.LENGTH_SHORT).show();
        }
    }

    private void showClearConfirmationDialog() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.logs_clear_confirm_title))
                .setMessage(getString(R.string.logs_clear_confirm_desc))
                .setPositiveButton(getString(R.string.btn_clear), (dialog, which) -> {
                    executor.execute(() -> {
                        LogDatabaseHelper.getInstance(LogActivity.this).clearLogs();
                        runOnUiThread(() -> {
                            allLogs.clear();
                            applyFilters();
                            Toast.makeText(LogActivity.this, "Logs cleared.", Toast.LENGTH_SHORT).show();
                        });
                    });
                })
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show();
    }

    @Override
    protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    // RecyclerView Adapter
    private class LogAdapter extends RecyclerView.Adapter<LogAdapter.LogViewHolder> {

        @NonNull
        @Override
        public LogViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ItemLogBinding itemBinding = ItemLogBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
            return new LogViewHolder(itemBinding);
        }

        @Override
        public void onBindViewHolder(@NonNull LogViewHolder holder, int position) {
            holder.bind(filteredLogs.get(position));
        }

        @Override
        public int getItemCount() {
            return filteredLogs.size();
        }

        class LogViewHolder extends RecyclerView.ViewHolder {
            private final ItemLogBinding itemBinding;

            LogViewHolder(ItemLogBinding binding) {
                super(binding.getRoot());
                this.itemBinding = binding;
            }

            void bind(LogEntry log) {
                itemBinding.tvLogTimestamp.setText(timeFormat.format(new Date(log.getTimestamp())));
                itemBinding.tvLogTag.setText(log.getTag());
                itemBinding.tvLogMessage.setText(log.getMessage());

                // Stylize based on Tag
                String tag = log.getTag().toUpperCase();
                String msg = log.getMessage().toUpperCase();
                
                int indicatorColor;
                int tagColor;

                if (tag.contains("API") || tag.contains("ACTION") || msg.contains("UNLOCK") || msg.contains("LOCK") || msg.contains("CLIMATE")) {
                    if (msg.contains("SUCCESS") || msg.contains("UNLOCKED") || msg.contains("LOCKED") || msg.contains("START")) {
                        indicatorColor = ContextCompat.getColor(LogActivity.this, R.color.action_unlock); // Green
                        tagColor = ContextCompat.getColor(LogActivity.this, R.color.action_unlock);
                    } else if (msg.contains("FAIL") || msg.contains("ERROR") || msg.contains("LOST")) {
                        indicatorColor = ContextCompat.getColor(LogActivity.this, R.color.action_lock); // Red
                        tagColor = ContextCompat.getColor(LogActivity.this, R.color.action_lock);
                    } else {
                        indicatorColor = ContextCompat.getColor(LogActivity.this, R.color.action_ac); // Blue
                        tagColor = ContextCompat.getColor(LogActivity.this, R.color.action_ac);
                    }
                } else if (tag.contains("GEOFENCE") || tag.contains("RECEIVER")) {
                    indicatorColor = ContextCompat.getColor(LogActivity.this, R.color.action_ac); // Blue
                    tagColor = ContextCompat.getColor(LogActivity.this, R.color.action_ac);
                } else if (tag.contains("BLE") || tag.contains("SCAN") || tag.contains("RSSI")) {
                    if (msg.contains("LOST") || msg.contains("TIMEOUT")) {
                        indicatorColor = ContextCompat.getColor(LogActivity.this, R.color.action_lock); // Red
                        tagColor = ContextCompat.getColor(LogActivity.this, R.color.action_lock);
                    } else {
                        indicatorColor = 0xFFFBC02D; // Yellow (Amber 700)
                        tagColor = 0xFFFBC02D;
                    }
                } else {
                    indicatorColor = ContextCompat.getColor(LogActivity.this, R.color.primary); // Teal/Cyan
                    tagColor = ContextCompat.getColor(LogActivity.this, R.color.primary);
                }

                itemBinding.viewTagIndicator.setBackgroundColor(indicatorColor);
                itemBinding.tvLogTag.setTextColor(tagColor);
            }
        }
    }
}
