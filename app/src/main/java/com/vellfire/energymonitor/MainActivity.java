package com.vellfire.energymonitor;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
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
        obdManager = new ObdManager(this);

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
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
            }
        }

        if (!perms.isEmpty()) {
            ActivityCompat.requestPermissions(this, perms.toArray(new String[0]), 101);
        } else {
            obdManager.startConnection();
        }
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
                obdManager.startConnection();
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
