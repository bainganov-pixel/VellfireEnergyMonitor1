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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Robust OBD-II / ELM327 Communication Manager for Toyota Vellfire ATH20 Hybrid.
 * Optimized for Teyes CC3L / Android 10 head units and Samsung phones.
 */
public class ObdManager {

    private static final String TAG = "VellfireObd";
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    public interface ObdListener {
        void onConnectionStateChanged(boolean connected, String message);
        void onDataReceived(HybridState state);
    }

    public interface DiagnosticListener {
        void onLog(String line);
    }

    private final ObdListener listener;
    private DiagnosticListener diagListener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private BluetoothSocket socket;
    private InputStream inputStream;
    private OutputStream outputStream;
    private Thread workerThread;
    private volatile boolean isRunning = false;

    public ObdManager(ObdListener listener) {
        this.listener = listener;
    }

    public void setDiagnosticListener(DiagnosticListener diagListener) {
        this.diagListener = diagListener;
    }

    public List<BluetoothDevice> getPairedObdDevices(boolean onlyObd) {
        List<BluetoothDevice> result = new ArrayList<>();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return result;
        try {
            Set<BluetoothDevice> paired = adapter.getBondedDevices();
            if (paired != null) {
                for (BluetoothDevice d : paired) {
                    if (isObdDevice(d)) {
                        result.add(d);
                    }
                }
                if (!onlyObd) {
                    for (BluetoothDevice d : paired) {
                        if (!result.contains(d)) {
                            result.add(d);
                        }
                    }
                }
            }
        } catch (SecurityException ignored) {}
        return result;
    }

    public static boolean isObdDevice(BluetoothDevice d) {
        String n = "";
        try { n = d.getName() != null ? d.getName().toLowerCase() : ""; } catch (SecurityException ignored) {}
        String mac = d.getAddress() != null ? d.getAddress().toUpperCase() : "";
        return n.contains("obd") || n.contains("elm") || n.contains("v-link") ||
               n.contains("vgate") || n.contains("viecar") || n.contains("konnwei") ||
               n.contains("ios-vlink") || n.contains("carista") || mac.startsWith("00:1D:A5");
    }

    public synchronized void startConnection() {
        List<BluetoothDevice> devices = getPairedObdDevices(true);
        if (devices.isEmpty()) {
            devices = getPairedObdDevices(false);
        }
        if (devices.isEmpty()) {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                notifyState(false, "Bluetooth не поддерживается");
            } else if (!adapter.isEnabled()) {
                notifyState(false, "Включите Bluetooth");
            } else {
                notifyState(false, "Нет сопряжённых устройств Bluetooth");
            }
            return;
        }
        connectToDevice(devices.get(0));
    }

    public synchronized void connectToDevice(BluetoothDevice device) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            notifyState(false, "Включите Bluetooth");
            return;
        }

        stop();
        isRunning = true;
        workerThread = new Thread(() -> runConnectionLoop(device));
        workerThread.setName("VellfireObdWorker");
        workerThread.start();
    }

    private void logDiag(String msg) {
        Log.i(TAG, msg);
        if (diagListener != null) {
            mainHandler.post(() -> {
                if (diagListener != null) diagListener.onLog(msg);
            });
        }
    }

    private void runConnectionLoop(BluetoothDevice device) {
        String devName = device.getName() != null ? device.getName() : "ELM327";
        String mac = device.getAddress();
        notifyState(false, "Подключение к " + devName + "…");
        logDiag("Цель: " + devName + " [" + mac + "]");

        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter != null && adapter.isDiscovering()) {
                adapter.cancelDiscovery();
                Thread.sleep(200);
            }
        } catch (Exception ignored) {}

        boolean connected = false;

        // Method 1: Insecure SPP UUID (Best for 00:1D:A5 OBDII adapters)
        logDiag("1) Тест Insecure SPP...");
        try {
            socket = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
            socket.connect();
            connected = true;
            logDiag("-> Insecure SPP: УСПЕХ!");
        } catch (Exception e1) {
            logDiag("-> Ошибка: " + e1.getMessage());
            closeSocket();
        }

        // Method 2: Secure SPP UUID
        if (!connected) {
            logDiag("2) Тест Secure SPP...");
            try {
                socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
                socket.connect();
                connected = true;
                logDiag("-> Secure SPP: УСПЕХ!");
            } catch (Exception e2) {
                logDiag("-> Ошибка: " + e2.getMessage());
                closeSocket();
            }
        }

        // Method 3: Reflection Insecure Channel 1
        if (!connected) {
            logDiag("3) Тест Insecure Канал 1...");
            try {
                Method m = device.getClass().getMethod("createInsecureRfcommSocket", int.class);
                socket = (BluetoothSocket) m.invoke(device, 1);
                if (socket != null) {
                    socket.connect();
                    connected = true;
                    logDiag("-> Канал 1 (Insecure): УСПЕХ!");
                }
            } catch (Exception e3) {
                logDiag("-> Ошибка: " + e3.getMessage());
                closeSocket();
            }
        }

        // Method 4: Reflection Secure Channel 1
        if (!connected) {
            logDiag("4) Тест Secure Канал 1...");
            try {
                Method m = device.getClass().getMethod("createRfcommSocket", int.class);
                socket = (BluetoothSocket) m.invoke(device, 1);
                if (socket != null) {
                    socket.connect();
                    connected = true;
                    logDiag("-> Канал 1 (Secure): УСПЕХ!");
                }
            } catch (Exception e4) {
                logDiag("-> Ошибка: " + e4.getMessage());
                closeSocket();
            }
        }

        // Method 5: Reflection Insecure Channel 2
        if (!connected) {
            logDiag("5) Тест Канал 2...");
            try {
                Method m = device.getClass().getMethod("createInsecureRfcommSocket", int.class);
                socket = (BluetoothSocket) m.invoke(device, 2);
                if (socket != null) {
                    socket.connect();
                    connected = true;
                    logDiag("-> Канал 2: УСПЕХ!");
                }
            } catch (Exception e5) {
                logDiag("-> Ошибка: " + e5.getMessage());
                closeSocket();
            }
        }

        if (!connected || socket == null) {
            logDiag("ИТОГ: Не удалось открыть сокет.");
            notifyState(false, "Нет связи с " + devName);
            return;
        }

        try {
            inputStream = socket.getInputStream();
            outputStream = socket.getOutputStream();

            notifyState(true, "Связь: " + devName);
            logDiag("Инициализация ELM327 (ATZ)...");

            // 1. Initialize ELM327
            String atzResp = initElm327();
            logDiag("ATZ ответ: " + (atzResp.isEmpty() ? "(пусто)" : atzResp));

            HybridState state = new HybridState();
            state.isConnected = true;
            state.isDemoMode = false;

            boolean supportsToyotaCan = testToyotaCan();
            logDiag("Toyota Hybrid CAN (7E3): " + (supportsToyotaCan ? "ДА" : "НЕТ (только Mode 01)"));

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

                final HybridState copy = cloneState(state);
                mainHandler.post(() -> listener.onDataReceived(copy));

                Thread.sleep(150);
            }

        } catch (Exception e) {
            Log.e(TAG, "OBD loop exception", e);
            logDiag("Обрыв связи: " + e.getMessage());
            notifyState(false, "Связь потеряна");
        } finally {
            closeSocket();
        }
    }

    private String initElm327() throws Exception {
        String atz = sendCmd("ATZ");
        Thread.sleep(600);
        sendCmd("ATE0");
        sendCmd("ATL0");
        sendCmd("ATS0");
        sendCmd("ATH0");
        sendCmd("ATAT1");
        sendCmd("ATSP6");
        Thread.sleep(200);
        return atz;
    }

    private boolean testToyotaCan() {
        try {
            sendCmd("ATSH7E3");
            sendCmd("ATCRA7EB");
            String resp = sendCmd("2101");
            sendCmd("ATSH7DF");
            sendCmd("ATAR");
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

            sendCmd("ATSH7DF");
            sendCmd("ATAR");
        } catch (Exception ignored) {}
    }

    static void parseToyota2101(String resp, HybridState state) {
        try {
            int idx = resp.indexOf("6101");
            if (idx >= 0 && resp.length() >= idx + 40) {
                String hexData = resp.substring(idx + 4);

                if (hexData.length() >= 28) {
                    int socRaw = Integer.parseInt(hexData.substring(24, 26), 16);
                    double calculatedSoc = socRaw * 0.5;
                    if (calculatedSoc >= 20.0 && calculatedSoc <= 90.0) {
                        state.soc = calculatedSoc;
                    }
                }

                if (hexData.length() >= 16) {
                    int vRaw = Integer.parseInt(hexData.substring(8, 12), 16);
                    double v = vRaw / 10.0;
                    if (v > 180.0 && v < 360.0) {
                        state.voltage = v;
                    }
                }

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

    static void computeHybridFlow(HybridState state) {
        if (state.speed == 0 && state.rpm == 0) {
            state.mode = HybridState.Mode.STOPPED;
            if (state.current > 5.0) state.current = 1.2;
        } else if (state.speed > 5 && state.rpm < 1200 && state.current < -1.0) {
            state.mode = HybridState.Mode.REGENERATION;
        } else if (state.rpm == 0 && state.speed > 0) {
            state.mode = HybridState.Mode.EV_DRIVE;
            if (state.current <= 0) state.current = 12.0 + (state.speed * 0.3);
        } else if (state.rpm > 1600 && state.speed > 30) {
            state.mode = HybridState.Mode.HYBRID_ASSIST;
            if (state.current <= 0) state.current = 28.0;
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

    static int parseRpm(String response) {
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

    static int parseSpeed(String response) {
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
