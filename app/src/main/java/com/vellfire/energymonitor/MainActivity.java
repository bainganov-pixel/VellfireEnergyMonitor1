package com.vellfire.energymonitor;

import android.Manifest;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity implements ObdManager.ObdListener {

    private EnergyFlowView energyFlowView;
    private TextView tvModeBadge;
    private TextView tvObdStatus;
    private TextView valSoc, valVoltage, valCurrent, valRpm, valSpeed, valTemp;
    private Button btnToggleDemo, btnConnectObd;

    private ObdManager obdManager;
    private HybridState currentState = new HybridState();

    private final Handler demoHandler = new Handler(Looper.getMainLooper());
    private Runnable demoRunnable;
    private int demoStep = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setFullscreenMode();
        setContentView(R.layout.activity_main);

        initViews();
        obdManager = new ObdManager(this, this);

        setupButtons();
        startDemoMode();
    }

    private void setFullscreenMode() {
        View decorView = getWindow().getDecorView();
        decorView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
        );
    }

    private void initViews() {
        energyFlowView = findViewById(R.id.energyFlowView);
        tvModeBadge = findViewById(R.id.tvModeBadge);
        tvObdStatus = findViewById(R.id.tvObdStatus);

        valSoc = findViewById(R.id.valSoc);
        valVoltage = findViewById(R.id.valVoltage);
        valCurrent = findViewById(R.id.valCurrent);
        valRpm = findViewById(R.id.valRpm);
        valSpeed = findViewById(R.id.valSpeed);
        valTemp = findViewById(R.id.valTemp);

        btnToggleDemo = findViewById(R.id.btnToggleDemo);
        btnConnectObd = findViewById(R.id.btnConnectObd);
    }

    private void setupButtons() {
        btnToggleDemo.setOnClickListener(v -> cycleDemoState());

        btnConnectObd.setOnClickListener(v -> {
            stopDemoMode();
            checkPermissionsAndConnect();
        });
    }

    private void startDemoMode() {
        currentState.isDemoMode = true;
        tvObdStatus.setText("РЕЖИМ: ДЕМО");
        tvObdStatus.setTextColor(ContextCompat.getColor(this, R.color.cyan_electric));

        demoRunnable = new Runnable() {
            @Override
            public void run() {
                if (currentState.isDemoMode) {
                    cycleDemoState();
                    demoHandler.postDelayed(this, 5000);
                }
            }
        };
        demoHandler.postDelayed(demoRunnable, 1000);
    }

    private void stopDemoMode() {
        currentState.isDemoMode = false;
        demoHandler.removeCallbacks(demoRunnable);
    }

    private void cycleDemoState() {
        demoStep = (demoStep + 1) % 5;
        switch (demoStep) {
            case 0:
                // EV Mode
                currentState.mode = HybridState.Mode.EV_DRIVE;
                currentState.soc = 46.5;
                currentState.voltage = 288.9;
                currentState.current = 14.2;
                currentState.rpm = 0;
                currentState.speed = 35;
                currentState.batteryTemp = 24.5;
                break;
            case 1:
                // Hybrid Assist (Engine + Motor acceleration)
                currentState.mode = HybridState.Mode.HYBRID_ASSIST;
                currentState.soc = 45.8;
                currentState.voltage = 279.4;
                currentState.current = 38.6;
                currentState.rpm = 2100;
                currentState.speed = 65;
                currentState.batteryTemp = 25.8;
                break;
            case 2:
                // Engine drive
                currentState.mode = HybridState.Mode.ENGINE_DRIVE;
                currentState.soc = 46.0;
                currentState.voltage = 286.0;
                currentState.current = 3.2;
                currentState.rpm = 1480;
                currentState.speed = 50;
                currentState.batteryTemp = 25.1;
                break;
            case 3:
                // Regeneration / Braking
                currentState.mode = HybridState.Mode.REGENERATION;
                currentState.soc = 47.2;
                currentState.voltage = 296.8;
                currentState.current = -22.5; // charging
                currentState.rpm = 0;
                currentState.speed = 28;
                currentState.batteryTemp = 26.2;
                break;
            case 4:
                // Charging while stopped/idle
                currentState.mode = HybridState.Mode.CHARGING_IDLE;
                currentState.soc = 47.8;
                currentState.voltage = 294.0;
                currentState.current = -15.0; // charging
                currentState.rpm = 1150;
                currentState.speed = 0;
                currentState.batteryTemp = 25.0;
                break;
        }
        applyStateToUi(currentState);
    }

    private void applyStateToUi(HybridState state) {
        energyFlowView.updateState(state);

        tvModeBadge.setText(state.mode.getTitle());
        switch (state.mode) {
            case REGENERATION:
            case CHARGING_IDLE:
                tvModeBadge.setTextColor(ContextCompat.getColor(this, R.color.green_regen));
                break;
            case ENGINE_DRIVE:
            case HYBRID_ASSIST:
                tvModeBadge.setTextColor(ContextCompat.getColor(this, R.color.amber_engine));
                break;
            default:
                tvModeBadge.setTextColor(ContextCompat.getColor(this, R.color.cyan_electric));
                break;
        }

        valSoc.setText(String.format("%.1f%%", state.soc));
        valVoltage.setText(String.format("%.1f В", state.voltage));
        valCurrent.setText(String.format("%+.1f А", state.current));
        valRpm.setText(state.rpm > 0 ? state.rpm + " RPM" : "0 RPM");
        valSpeed.setText(state.speed + " км/ч");
        valTemp.setText(String.format("%.1f °C", state.batteryTemp));
    }

    private void checkPermissionsAndConnect() {
        List<String> perms = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.BLUETOOTH_SCAN);
            }
        }
        // Always request Fine Location (required by Android 10-15 for BT discovery)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }

        if (!perms.isEmpty()) {
            ActivityCompat.requestPermissions(this, perms.toArray(new String[0]), 101);
        } else {
            ensureLocationAndOpenDialog();
        }
    }

    private void ensureLocationAndOpenDialog() {
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        boolean locEnabled = lm != null && (lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER));
        if (!locEnabled) {
            new AlertDialog.Builder(this)
                    .setTitle("Включите Геолокацию (GPS)")
                    .setMessage("Android требует включить Геолокацию для поиска Bluetooth-устройств в эфире.")
                    .setPositiveButton("Включить", (d, w) -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                    .setNegativeButton("Пропустить", (d, w) -> showObdConnectionDialog())
                    .show();
        } else {
            showObdConnectionDialog();
        }
    }

    private void showObdConnectionDialog() {
        BluetoothAdapter btAdapter = BluetoothAdapter.getDefaultAdapter();
        if (btAdapter == null) {
            Toast.makeText(this, "Bluetooth не поддерживается устройством", Toast.LENGTH_LONG).show();
            return;
        }
        if (!btAdapter.isEnabled()) {
            Toast.makeText(this, "Включите Bluetooth в настройках!", Toast.LENGTH_LONG).show();
            return;
        }

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackgroundColor(Color.parseColor("#0D1526"));
        container.setPadding(24, 20, 24, 16);

        TextView title = new TextView(this);
        title.setText("🔍 Поиск ELM327 по Bluetooth…");
        title.setTextColor(Color.parseColor("#00E5FF"));
        title.setTextSize(15f);
        title.setPadding(0, 0, 0, 10);
        container.addView(title);

        List<BluetoothDevice> devices = new ArrayList<>();
        List<String> labels = new ArrayList<>();

        ListView listView = new ListView(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, labels) {
            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull android.view.ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                TextView tv = v.findViewById(android.R.id.text1);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(13.5f);
                return v;
            }
        };
        listView.setAdapter(adapter);
        listView.setBackgroundColor(Color.parseColor("#13203B"));
        LinearLayout.LayoutParams lpList = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 240);
        container.addView(listView, lpList);

        // Pre-fill ONLY OBD/ELM paired devices (Dr. Prius style - no clutter!)
        List<BluetoothDevice> obdPaired = obdManager.getPairedObdDevices(true);
        for (BluetoothDevice d : obdPaired) {
            String name = "OBD";
            try { name = d.getName() != null ? d.getName() : "OBD"; } catch (SecurityException ignored) {}
            devices.add(d);
            labels.add("[Сохранён] " + name + "  [" + d.getAddress() + "]");
        }
        // Ensure known Vellfire adapter MAC is always directly accessible
        boolean hasKnownMac = false;
        for (BluetoothDevice d : devices) {
            if ("00:1D:A5:02:A2:66".equalsIgnoreCase(d.getAddress())) {
                hasKnownMac = true;
                break;
            }
        }
        if (!hasKnownMac) {
            try {
                BluetoothDevice directObd = btAdapter.getRemoteDevice("00:1D:A5:02:A2:66");
                devices.add(directObd);
                labels.add("[Прямой MAC] OBDII  [00:1D:A5:02:A2:66]");
            } catch (Exception ignored) {}
        }
        adapter.notifyDataSetChanged();

        TextView logView = new TextView(this);
        logView.setTextColor(Color.parseColor("#00E5FF"));
        logView.setTextSize(12f);
        logView.setPadding(8, 12, 8, 8);
        logView.setText("Показаны только OBD/ELM адаптеры. Идёт поиск рядом (Classic + BLE)…");

        ScrollView scroll = new ScrollView(this);
        scroll.addView(logView);
        LinearLayout.LayoutParams lpScroll = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 200);
        container.addView(scroll, lpScroll);

        final Runnable[] refreshHolder = new Runnable[1];
        final android.widget.AdapterView<?> unused = null;

        final Object lock = new Object();
        final java.util.List<String> seenMacs = new ArrayList<>();
        for (BluetoothDevice d : devices) {
            if (d.getAddress() != null) seenMacs.add(d.getAddress());
        }

        final class DeviceAdder {
            void add(BluetoothDevice device, String extraName, String tag, boolean allowUnknown) {
                if (device == null) return;
                String mac = device.getAddress();
                if (mac == null) return;

                String name = extraName;
                if (name == null || name.isEmpty()) {
                    try { name = device.getName(); } catch (SecurityException ignored) {}
                }
                if (name == null || name.isEmpty()) name = "Устройство";

                for (int i = 0; i < devices.size(); i++) {
                    if (mac.equals(devices.get(i).getAddress())) {
                        String cur = labels.get(i);
                        if (cur.startsWith("[Сохранён]")) {
                            labels.set(i, cur.replace("[Сохранён]", "[В ЭФИРЕ]"));
                            adapter.notifyDataSetChanged();
                        }
                        return;
                    }
                }

                boolean isObd = ObdManager.isObdDevice(device) ||
                        name.toLowerCase().contains("obd") ||
                        name.toLowerCase().contains("elm") ||
                        name.toLowerCase().contains("v-link");

                if (!isObd && !allowUnknown) return;

                if (isObd) {
                    devices.add(0, device);
                    labels.add(0, "[" + tag + "] " + name + "  [" + mac + "]");
                } else {
                    devices.add(device);
                    labels.add("[" + tag + "] " + name + "  [" + mac + "]");
                }
                adapter.notifyDataSetChanged();
            }
        }
        final DeviceAdder deviceAdder = new DeviceAdder();

        final BroadcastReceiver discoveryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                    BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    String extraName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME);
                    // Show all discovered Classic BT devices so none are silently filtered out
                    deviceAdder.add(device, extraName, "Найден", true);
                } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                    title.setText("Выберите ELM327 (поиск завершён):");
                }
            }
        };

        // Also scan BLE (BT 4.0) devices simultaneously
        final BluetoothLeScanner bleScanner = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) ? btAdapter.getBluetoothLeScanner() : null;
        final ScanCallback bleCallback = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) ? new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                if (result != null && result.getDevice() != null) {
                    String recName = (result.getScanRecord() != null) ? result.getScanRecord().getDeviceName() : null;
                    deviceAdder.add(result.getDevice(), recName, "BLE", false);
                }
            }
        } : null;

        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        registerReceiver(discoveryReceiver, filter);

        try {
            if (btAdapter.isDiscovering()) btAdapter.cancelDiscovery();
            btAdapter.startDiscovery();
            if (bleScanner != null && bleCallback != null) {
                bleScanner.startScan(bleCallback);
            }
        } catch (SecurityException se) {
            title.setText("Нет прав на поиск Bluetooth");
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(container)
                .setPositiveButton("Сканировать снова", null)
                .setNeutralButton("Все BT", null)
                .setNegativeButton("Закрыть", (d, w) -> {})
                .create();

        dialog.setOnDismissListener(d -> {
            obdManager.setDiagnosticListener(null);
            try {
                if (btAdapter.isDiscovering()) btAdapter.cancelDiscovery();
                if (bleScanner != null && bleCallback != null) bleScanner.stopScan(bleCallback);
            } catch (SecurityException ignored) {}
            try {
                unregisterReceiver(discoveryReceiver);
            } catch (Exception ignored) {}
        });

        obdManager.setDiagnosticListener(line -> {
            logView.append("\n" + line);
            scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            if (line.contains("Toyota Hybrid CAN") && dialog.isShowing()) {
                demoHandler.postDelayed(() -> {
                    if (dialog.isShowing()) dialog.dismiss();
                }, 1500);
            }
        });

        listView.setOnItemClickListener((parent, view, position, id) -> {
            try {
                if (btAdapter.isDiscovering()) btAdapter.cancelDiscovery();
                if (bleScanner != null && bleCallback != null) bleScanner.stopScan(bleCallback);
            } catch (SecurityException ignored) {}
            title.setText("Подключение…");
            logView.setText("Запуск теста подключения...");
            obdManager.connectToDevice(devices.get(position));
        });

        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            title.setText("🔍 Поиск ELM327 (Classic + BLE)…");
            try {
                if (btAdapter.isDiscovering()) btAdapter.cancelDiscovery();
                btAdapter.startDiscovery();
                if (bleScanner != null && bleCallback != null) {
                    bleScanner.stopScan(bleCallback);
                    bleScanner.startScan(bleCallback);
                }
            } catch (SecurityException ignored) {}
        });

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            for (BluetoothDevice d : obdManager.getPairedObdDevices(false)) {
                boolean exists = false;
                for (BluetoothDevice ex : devices) {
                    if (ex.getAddress().equals(d.getAddress())) { exists = true; break; }
                }
                if (!exists) {
                    String name = "BT";
                    try { name = d.getName() != null ? d.getName() : "BT"; } catch (SecurityException ignored) {}
                    devices.add(d);
                    labels.add("[Другое] " + name + "  [" + d.getAddress() + "]");
                }
            }
            adapter.notifyDataSetChanged();
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 101) {
            boolean allGranted = true;
            for (int r : grantResults) {
                if (r != PackageManager.PERMISSION_GRANTED) allGranted = false;
            }
            if (allGranted) {
                ensureLocationAndOpenDialog();
            } else {
                Toast.makeText(this, "Требуются разрешения Bluetooth для связи с ELM327", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    public void onConnectionStateChanged(boolean connected, String message) {
        tvObdStatus.setText(message);
        tvObdStatus.setTextColor(connected ?
                ContextCompat.getColor(this, R.color.green_regen) :
                ContextCompat.getColor(this, R.color.amber_engine));
        if (connected) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onDataReceived(HybridState state) {
        this.currentState = state;
        applyStateToUi(state);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopDemoMode();
        if (obdManager != null) {
            obdManager.stop();
        }
    }
}
