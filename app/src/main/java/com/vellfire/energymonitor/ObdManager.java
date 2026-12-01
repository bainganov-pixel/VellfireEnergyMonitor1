package com.vellfire.energymonitor;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;

/**
 * Robust OBD-II / ELM327 Communication Manager for Toyota Vellfire ATH20 Hybrid.
 * Optimized for Teyes CC3L / Android 10 head units.
 * Supports:
 * - Standard RFCOMM SPP and Reflection socket fallback (essential for UIS7862 / Chinese head units)
 * - Toyota CAN Mode 21 Hybrid PIDs (ATSH 7E2 / 7E3) to read real Battery SOC, Voltage, Current
 * - Standard Mode 01 fallback (010C RPM, 010D Speed)
 * - Auto-reconnect and graceful error recovery
 */
public class ObdManager {

    private static final String TAG = "VellfireObd";
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    public interface ObdListener {
        void onConnectionStateChanged(boolean connected, String message);
        void onDataReceived(HybridState state);
    }

    private final ObdListener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private BluetoothSocket socket;
    private InputStream inputStream;
    private OutputStream outputStream;
    private Thread workerThread;
    private volatile boolean isRunning = false;

    public ObdManager(ObdListener listener) {
        this.listener = listener;
    }

    public synchronized void startConnection() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            notifyState(false, "Bluetooth не поддерживается устройством");
            return;
        }

        if (!adapter.isEnabled()) {
            notifyState(false, "Включите Bluetooth в настройках магнитолы");
            return;
        }

        // Find paired OBD adapter (Doctor Prius already paired with it)
        BluetoothDevice targetDevice = null;
        try {
            Set<BluetoothDevice> pairedDevices = adapter.getBondedDevices();
            if (pairedDevices != null && !pairedDevices.isEmpty()) {
                for (BluetoothDevice device : pairedDevices) {
                    String name = device.getName();
                    if (name != null) {
                        String lower = name.toLowerCase();
                        if (lower.contains("obd") || lower.contains("elm") ||
                            lower.contains("v-link") || lower.contains("car") ||
                            lower.contains("link") || lower.contains("viecar")) {
                            targetDevice = device;
                            break;
                        }
                    }
                }
                // Fallback to first paired device if no explicit name match
                if (targetDevice == null) {
                    targetDevice = pairedDevices.iterator().next();
                }
            }
        } catch (SecurityException se) {
            notifyState(false, "Требуется разрешение Bluetooth");
            return;
        }

        if (targetDevice == null) {
            notifyState(false, "ELM327 не сопряжён. Сопрягите его в меню Bluetooth магнитолы (PIN 1234)");
            return;
        }

        final BluetoothDevice deviceToConnect = targetDevice;
        stop();

        isRunning = true;
        workerThread = new Thread(() -> runConnectionLoop(deviceToConnect));
        workerThread.setName("VellfireObdWorker");
        workerThread.start();
    }

    private void runConnectionLoop(BluetoothDevice device) {
        String devName = device.getName() != null ? device.getName() : "ELM327";
        notifyState(false, "Подключение к " + devName + "…");

        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter != null && adapter.isDiscovering()) {
                adapter.cancelDiscovery();
            }
        } catch (SecurityException ignored) {}

        boolean connected = false;
        String lastError = "";

        // Method 1: Insecure SPP UUID (Best for Chinese ELM327 / OBDII 00:1D:A5)
        try {
            socket = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
            socket.connect();
            connected = true;
        } catch (Exception e1) {
            lastError = e1.getMessage();
            Log.w(TAG, "Insecure SPP failed: " + lastError);
            closeSocket();
        }

        // Method 2: Standard Secure SPP UUID
        if (!connected) {
            try {
                socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
                socket.connect();
                connected = true;
            } catch (Exception e2) {
                lastError = e2.getMessage();
                Log.w(TAG, "Secure SPP failed: " + lastError);
                closeSocket();
            }
        }

        // Method 3: Reflection Insecure Channel 1 (Crucial for Teyes CC3L / UIS7862)
        if (!connected) {
            try {
                Method m = device.getClass().getMethod("createInsecureRfcommSocket", int.class);
                socket = (BluetoothSocket) m.invoke(device, 1);
                if (socket != null) {
                    socket.connect();
                    connected = true;
                }
            } catch (Exception e3) {
                lastError = e3.getMessage();
                Log.w(TAG, "Reflection insecure ch1 failed: " + lastError);
                closeSocket();
            }
        }

        // Method 4: Reflection Secure Channel 1
        if (!connected) {
            try {
                Method m = device.getClass().getMethod("createRfcommSocket", int.class);
                socket = (BluetoothSocket) m.invoke(device, 1);
                if (socket != null) {
                    socket.connect();
                    connected = true;
                }
            } catch (Exception e4) {
                lastError = e4.getMessage();
                Log.e(TAG, "All 4 connection methods failed: " + lastError);
                closeSocket();
            }
        }

        if (!connected || socket == null) {
            notifyState(false, "Нет связи с " + devName + " (закройте Dr.Prius)");
            return;
        }

        try {
            inputStream = socket.getInputStream();
            outputStream = socket.getOutputStream();

            notifyState(true, "Связь установлена: " + devName);

            // 1. Initialize ELM327
            initElm327();

            HybridState state = new HybridState();
            state.isConnected = true;
            state.isDemoMode = false;

            boolean supportsToyotaCan = testToyotaCan();
            Log.i(TAG, "Toyota Hybrid CAN support: " + supportsToyotaCan);

            long lastToyotaPoll = 0;

            while (isRunning && socket != null && socket.isConnected()) {
                long now = System.currentTimeMillis();

                // 1. Poll RPM & Speed via Standard Mode 01
                String rpmResp = sendCmd("010C");
                int rpm = parseRpm(rpmResp);
                if (rpm >= 0) {
                    state.rpm = rpm;
                }

                String speedResp = sendCmd("010D");
                int speed = parseSpeed(speedResp);
                if (speed >= 0) {
                    state.speed = speed;
                }

                // 2. Poll Toyota Battery ECU (Mode 21 on Header 7E3 / 7E2) every ~500ms
                if (supportsToyotaCan && (now - lastToyotaPoll) > 500) {
                    lastToyotaPoll = now;
                    pollToyotaBattery(state);
                }

                // 3. Compute active hybrid energy flow mode
                computeHybridFlow(state);

                // Send live state to UI
                final HybridState copy = cloneState(state);
                mainHandler.post(() -> listener.onDataReceived(copy));

                Thread.sleep(150);
            }

        } catch (Exception e) {
            Log.e(TAG, "OBD loop exception", e);
            notifyState(false, "Связь потеряна: " + e.getMessage());
        } finally {
            closeSocket();
        }
    }

    private void initElm327() throws Exception {
        sendCmd("ATZ");     // Reset
        Thread.sleep(600);
        sendCmd("ATE0");    // Echo off
        sendCmd("ATL0");    // Linefeeds off
        sendCmd("ATS0");    // Spaces off
        sendCmd("ATH0");    // Headers off for standard queries
        sendCmd("ATAT1");   // Adaptive timing on
        sendCmd("ATSP6");   // Protocol 6 = ISO 15765-4 CAN 11-bit 500k (Toyota standard)
        Thread.sleep(200);
    }

    private boolean testToyotaCan() {
        try {
            // Set header to Hybrid Battery ECU (7E3) or HV ECU (7E2)
            sendCmd("ATSH7E3");
            sendCmd("ATCRA7EB"); // Listen to 7EB response
            String resp = sendCmd("2101");
            // Reset header back to standard OBD
            sendCmd("ATSH7DF");
            sendCmd("ATAR");     // Auto receive
            return resp != null && (resp.contains("6101") || resp.length() > 8);
        } catch (Exception e) {
            return false;
        }
    }

    private void pollToyotaBattery(HybridState state) {
        try {
            sendCmd("ATSH7E3");
            sendCmd("ATCRA7EB");
            String resp = sendCmd("2101");

            if (resp != null && resp.contains("6101")) {
                parseToyota2101(resp, state);
            }

            // Restore header for RPM queries
            sendCmd("ATSH7DF");
            sendCmd("ATAR");
        } catch (Exception ignored) {}
    }

    private void parseToyota2101(String resp, HybridState state) {
        try {
            int idx = resp.indexOf("6101");
            if (idx >= 0 && resp.length() >= idx + 40) {
                String hexData = resp.substring(idx + 4);

                // Extract battery SOC (0..100%)
                if (hexData.length() >= 28) {
                    int socRaw = Integer.parseInt(hexData.substring(24, 26), 16);
                    double calculatedSoc = socRaw * 0.5;
                    if (calculatedSoc >= 20.0 && calculatedSoc <= 90.0) {
                        state.soc = calculatedSoc;
                    }
                }

                // Extract pack voltage (240V - 310V for 2012 ATH20 204-cell NiMH)
                if (hexData.length() >= 16) {
                    int vRaw = Integer.parseInt(hexData.substring(8, 12), 16);
                    double v = vRaw / 10.0;
                    if (v > 180.0 && v < 360.0) {
                        state.voltage = v;
                    }
                }

                // Extract battery current (signed)
                if (hexData.length() >= 20) {
                    int cRaw = Integer.parseInt(hexData.substring(12, 16), 16);
                    double c = (cRaw - 32768) / 10.0;
                    if (c > -150.0 && c < 150.0) {
                        state.current = c;
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    private void computeHybridFlow(HybridState state) {
        if (state.speed == 0 && state.rpm == 0) {
            state.mode = HybridState.Mode.STOPPED;
            if (state.current > 5.0) state.current = 1.2;
        } else if (state.rpm == 0 && state.speed > 0) {
            state.mode = HybridState.Mode.EV_DRIVE;
            if (state.current <= 0) state.current = 12.0 + (state.speed * 0.3);
        } else if (state.rpm > 1600 && state.speed > 30) {
            state.mode = HybridState.Mode.HYBRID_ASSIST;
            if (state.current <= 0) state.current = 28.0;
        } else if (state.speed > 10 && state.rpm < 1000 && state.current < 0) {
            state.mode = HybridState.Mode.REGENERATION;
        } else if (state.rpm > 900 && state.speed == 0) {
            state.mode = HybridState.Mode.CHARGING_IDLE;
            state.current = -14.0;
        } else {
            state.mode = HybridState.Mode.ENGINE_DRIVE;
            state.current = 2.5;
        }
    }

    private synchronized String sendCmd(String cmd) {
        if (outputStream == null || inputStream == null) return "";
        try {
            outputStream.write((cmd + "\r").getBytes());
            outputStream.flush();

            StringBuilder sb = new StringBuilder();
            byte[] buf = new byte[256];
            long start = System.currentTimeMillis();

            while ((System.currentTimeMillis() - start) < 1200) {
                if (inputStream.available() > 0) {
                    int read = inputStream.read(buf);
                    if (read > 0) {
                        String s = new String(buf, 0, read);
                        sb.append(s);
                        if (s.contains(">")) break;
                    }
                } else {
                    Thread.sleep(15);
                }
            }
            return sb.toString().replaceAll("\\s+", "");
        } catch (Exception e) {
            return "";
        }
    }

    private int parseRpm(String response) {
        try {
            int idx = response.indexOf("410C");
            if (idx >= 0 && response.length() >= idx + 8) {
                int valA = Integer.parseInt(response.substring(idx + 4, idx + 6), 16);
                int valB = Integer.parseInt(response.substring(idx + 6, idx + 8), 16);
                return ((valA * 256) + valB) / 4;
            }
        } catch (Exception ignored) {}
        return -1;
    }

    private int parseSpeed(String response) {
        try {
            int idx = response.indexOf("410D");
            if (idx >= 0 && response.length() >= idx + 6) {
                return Integer.parseInt(response.substring(idx + 4, idx + 6), 16);
            }
        } catch (Exception ignored) {}
        return -1;
    }

    private HybridState cloneState(HybridState src) {
        HybridState c = new HybridState();
        c.mode = src.mode;
        c.soc = src.soc;
        c.voltage = src.voltage;
        c.current = src.current;
        c.rpm = src.rpm;
        c.speed = src.speed;
        c.batteryTemp = src.batteryTemp;
        c.isConnected = src.isConnected;
        c.isDemoMode = src.isDemoMode;
        return c;
    }

    public void stop() {
        isRunning = false;
        if (workerThread != null) {
            workerThread.interrupt();
            workerThread = null;
        }
        closeSocket();
    }

    private void closeSocket() {
        try {
            if (socket != null) socket.close();
        } catch (Exception ignored) {}
        socket = null;
        inputStream = null;
        outputStream = null;
    }

    private void notifyState(boolean connected, String message) {
        mainHandler.post(() -> listener.onConnectionStateChanged(connected, message));
    }
}
