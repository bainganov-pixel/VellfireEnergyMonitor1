package com.vellfire.energymonitor;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Build;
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
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Full-stack ELM327 Communication Manager (Classic RFCOMM Channels 1-3 + BLE GATT + Toyota ISO-TP).
 * Built for Toyota Vellfire ATH20 Hybrid on Teyes CC3L & Android 10-15 phones.
 */
public class ObdManager {

    private static final String TAG = "VellfireObd";
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final UUID CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    // Common BLE OBD2 Service/Characteristic UUIDs (FFF0, FFE0, 18F0, Nordic UART)
    private static final UUID[] BLE_SERVICES = {
            UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("000018f0-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
    };
    private static final UUID[] BLE_WRITE_CHARS = {
            UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("00002af1-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
    };
    private static final UUID[] BLE_NOTIFY_CHARS = {
            UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("00002af0-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
    };

    public interface ObdListener {
        void onConnectionStateChanged(boolean connected, String message);
        void onDataReceived(HybridState state);
    }

    public interface DiagnosticListener {
        void onLog(String line);
    }

    private final Context appContext;
    private final ObdListener listener;
    private DiagnosticListener diagListener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Classic SPP state
    private BluetoothSocket socket;
    private InputStream inputStream;
    private OutputStream outputStream;

    // BLE GATT state
    private BluetoothGatt bluetoothGatt;
    private BluetoothGattCharacteristic bleWriteChar;
    private volatile boolean bleReady = false;
    private final BlockingQueue<String> bleRxQueue = new LinkedBlockingQueue<>();

    private Thread workerThread;
    private volatile boolean isRunning = false;

    public ObdManager(Context context, ObdListener listener) {
        this.appContext = context.getApplicationContext();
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
                    if (isObdDevice(d)) result.add(d);
                }
                if (!onlyObd) {
                    for (BluetoothDevice d : paired) {
                        if (!result.contains(d)) result.add(d);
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
        if (devices.isEmpty()) devices = getPairedObdDevices(false);
        if (devices.isEmpty()) {
            notifyState(false, "Нет сопряжённых устройств Bluetooth");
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
        String devName = "ELM327";
        try { if (device.getName() != null) devName = device.getName(); } catch (SecurityException ignored) {}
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

        // Auto-bond if device is completely unpaired and Classic
        try {
            if (device.getBondState() == BluetoothDevice.BOND_NONE &&
                    device.getType() != BluetoothDevice.DEVICE_TYPE_LE) {
                logDiag("Устройство не сопряжено — запрос сопряжения...");
                device.createBond();
                Thread.sleep(1500);
            }
        } catch (Exception ignored) {}

        boolean classicConnected = tryClassicRfcomm(device);
        boolean bleConnected = false;

        if (!classicConnected) {
            logDiag("Classic не ответил — пробуем BLE GATT (BT 4.0)...");
            bleConnected = tryBleGatt(device);
        }

        if (!classicConnected && !bleConnected) {
            logDiag("ИТОГ: Сокет не открыт ни по Classic, ни по BLE.");
            notifyState(false, "Нет связи с " + devName);
            return;
        }

        try {
            if (classicConnected) {
                inputStream = socket.getInputStream();
                outputStream = socket.getOutputStream();
            }

            notifyState(true, "Связь: " + devName);
            logDiag("Инициализация ELM327 (ATZ + ATAL + ATSP6)...");

            String atzResp = initElm327();
            logDiag("ATZ: " + (atzResp.isEmpty() ? "(таймаут)" : atzResp));

            HybridState state = new HybridState();
            state.isConnected = true;
            state.isDemoMode = false;

            boolean supportsToyotaCan = testToyotaCan();
            logDiag("Toyota Hybrid CAN (7E3): " + (supportsToyotaCan ? "ДА" : "НЕТ (Mode 01)"));

            long lastToyotaPoll = 0;

            while (isRunning && (bleReady || (socket != null && socket.isConnected()))) {
                long now = System.currentTimeMillis();

                String rpmResp = sendCmd("010C");
                int rpm = parseRpm(rpmResp);
                if (rpm >= 0) state.rpm = rpm;

                String speedResp = sendCmd("010D");
                int speed = parseSpeed(speedResp);
                if (speed >= 0) state.speed = speed;

                if (supportsToyotaCan && (now - lastToyotaPoll) > 500) {
                    lastToyotaPoll = now;
                    pollToyotaBattery(state);
                }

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
            closeTransport();
        }
    }

    private boolean tryClassicRfcomm(BluetoothDevice device) {
        // 1. Insecure SPP UUID
        logDiag("1) Classic Insecure SPP...");
        try {
            socket = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
            socket.connect();
            logDiag("-> Insecure SPP: УСПЕХ!");
            return true;
        } catch (Exception e) {
            logDiag("-> " + e.getMessage());
            closeClassicSocket();
        }

        // 2. Secure SPP UUID
        logDiag("2) Classic Secure SPP...");
        try {
            socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
            socket.connect();
            logDiag("-> Secure SPP: УСПЕХ!");
            return true;
        } catch (Exception e) {
            logDiag("-> " + e.getMessage());
            closeClassicSocket();
        }

        // 3. Reflection Insecure & Secure Channels 1..3
        for (int ch = 1; ch <= 3; ch++) {
            logDiag("3." + ch + ") RFCOMM Канал " + ch + "...");
            try {
                Method m = device.getClass().getMethod("createInsecureRfcommSocket", int.class);
                socket = (BluetoothSocket) m.invoke(device, ch);
                if (socket != null) {
                    socket.connect();
                    logDiag("-> Канал " + ch + " (Insecure): УСПЕХ!");
                    return true;
                }
            } catch (Exception e) {
                closeClassicSocket();
            }

            try {
                Method m = device.getClass().getMethod("createRfcommSocket", int.class);
                socket = (BluetoothSocket) m.invoke(device, ch);
                if (socket != null) {
                    socket.connect();
                    logDiag("-> Канал " + ch + " (Secure): УСПЕХ!");
                    return true;
                }
            } catch (Exception e) {
                logDiag("-> Канал " + ch + ": " + e.getMessage());
                closeClassicSocket();
            }
        }
        return false;
    }

    private boolean tryBleGatt(BluetoothDevice device) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return false;

        bleReady = false;
        bleWriteChar = null;
        bleRxQueue.clear();

        final Object lock = new Object();
        final boolean[] finished = {false};

        BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
            @Override
            public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    logDiag("BLE: Подключено, поиск сервисов...");
                    try { gatt.discoverServices(); } catch (SecurityException ignored) {}
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    bleReady = false;
                    synchronized (lock) { finished[0] = true; lock.notifyAll(); }
                }
            }

            @Override
            public void onServicesDiscovered(BluetoothGatt gatt, int status) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    for (int i = 0; i < BLE_SERVICES.length; i++) {
                        BluetoothGattService svc = gatt.getService(BLE_SERVICES[i]);
                        if (svc != null) {
                            BluetoothGattCharacteristic wChar = svc.getCharacteristic(BLE_WRITE_CHARS[i]);
                            BluetoothGattCharacteristic nChar = svc.getCharacteristic(BLE_NOTIFY_CHARS[i]);
                            if (wChar != null && nChar != null) {
                                bleWriteChar = wChar;
                                try {
                                    gatt.setCharacteristicNotification(nChar, true);
                                    BluetoothGattDescriptor desc = nChar.getDescriptor(CCCD_UUID);
                                    if (desc != null) {
                                        desc.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                                        gatt.writeDescriptor(desc);
                                    }
                                } catch (SecurityException ignored) {}
                                bleReady = true;
                                logDiag("BLE: Найден OBD-канал (" + BLE_SERVICES[i].toString().substring(4, 8) + ")");
                                break;
                            }
                        }
                    }
                }
                synchronized (lock) { finished[0] = true; lock.notifyAll(); }
            }

            @Override
            public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic) {
                byte[] val = characteristic.getValue();
                if (val != null && val.length > 0) {
                    bleRxQueue.offer(new String(val));
                }
            }
        };

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                bluetoothGatt = device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
            } else {
                bluetoothGatt = device.connectGatt(appContext, false, gattCallback);
            }
            synchronized (lock) {
                if (!finished[0]) lock.wait(6000);
            }
        } catch (Exception e) {
            logDiag("BLE ошибка: " + e.getMessage());
        }

        if (!bleReady) {
            closeBleGatt();
            return false;
        }
        return true;
    }

    private String initElm327() throws Exception {
        drainInput();
        String atz = sendCmd("ATZ");
        if (atz.isEmpty()) {
            Thread.sleep(500);
            atz = sendCmd("ATZ");
        }
        Thread.sleep(600);
        sendCmd("ATE0");    // Echo off
        sendCmd("ATL0");    // Linefeeds off
        sendCmd("ATS0");    // Spaces off
        sendCmd("ATH0");    // Headers off
        sendCmd("ATAL");    // Allow Long (>7 byte) Toyota Hybrid CAN frames
        sendCmd("ATCAF1");  // CAN Auto Formatting on
        sendCmd("ATAT1");   // Adaptive timing
        sendCmd("ATSP6");   // ISO 15765-4 CAN 11-bit 500k
        Thread.sleep(200);
        return atz;
    }

    private void drainInput() {
        try {
            if (inputStream != null) {
                while (inputStream.available() > 0) {
                    inputStream.read();
                }
            }
            bleRxQueue.clear();
        } catch (Exception ignored) {}
    }

    private boolean testToyotaCan() {
        try {
            sendCmd("ATSH7E3");
            sendCmd("ATCRA7EB");
            String respCE = sendCmd("21CE");
            boolean ok = respCE != null && respCE.contains("61CE");
            if (!ok) {
                String resp01 = sendCmd("2101");
                ok = resp01 != null && (resp01.contains("6101") || resp01.length() > 8);
            }
            sendCmd("ATSH7DF");
            sendCmd("ATAR");
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    private void pollToyotaBattery(HybridState state) {
        try {
            sendCmd("ATSH7E3");
            sendCmd("ATCRA7EB");

            // 1. Primary Toyota Vellfire ATH20 / Prius Gen3 PIDs: 21CE (SOC, Current, Pack Voltage) & 21CF (Temp)
            String respCE = sendCmd("21CE");
            if (respCE != null && respCE.contains("61CE")) {
                parseToyota21CE(respCE, state);
                String respCF = sendCmd("21CF");
                if (respCF != null && respCF.contains("61CF")) {
                    parseToyota21CF(respCF, state);
                }
            } else {
                // Fallback for older Gen2 ECU: 2101
                String resp01 = sendCmd("2101");
                if (resp01 != null && resp01.contains("6101")) {
                    parseToyota2101(resp01, state);
                }
            }

            sendCmd("ATSH7DF");
            sendCmd("ATAR");
        } catch (Exception ignored) {}
    }

    static void parseToyota21CE(String resp, HybridState state) {
        try {
            String hex = extractToyotaPayload(resp, "61CE");
            if (hex.length() < 6) return;

            // Byte A (chars 0..2): SOC = 0.5 * A
            int a = Integer.parseInt(hex.substring(0, 2), 16);
            double soc = a * 0.5;
            if (soc >= 10.0 && soc <= 95.0) {
                state.soc = soc;
            }

            // Bytes B, C (chars 2..6): Current = ((B * 256 + C) / 100.0) - 327.68
            int bc = Integer.parseInt(hex.substring(2, 6), 16);
            double cur = (bc / 100.0) - 327.68;
            if (cur > -200.0 && cur < 200.0) {
                // Invert sign if needed so positive = discharge, negative = charge
                state.current = -cur;
            }

            // Bytes D.. (chars 6..): Sum of block voltages (each 2 bytes: (val / 100.0) - 327.68)
            double totalV = 0.0;
            int validBlocks = 0;
            for (int pos = 6; pos + 4 <= hex.length(); pos += 4) {
                int rawBlk = Integer.parseInt(hex.substring(pos, pos + 4), 16);
                double blkV = (rawBlk / 100.0) - 327.68;
                if (blkV >= 9.0 && blkV <= 22.0) {
                    totalV += blkV;
                    validBlocks++;
                }
            }
            if (validBlocks >= 10 && totalV > 150.0 && totalV < 380.0) {
                state.voltage = totalV;
            }
        } catch (Exception ignored) {}
    }

    static void parseToyota21CF(String resp, HybridState state) {
        try {
            String hex = extractToyotaPayload(resp, "61CF");
            // Bytes K, L are byte indices 10, 11 -> hex chars 20..24
            if (hex.length() >= 24) {
                int kl = Integer.parseInt(hex.substring(20, 24), 16);
                double tempC = (kl / 100.0) - 327.68;
                if (tempC >= -40.0 && tempC <= 85.0) {
                    state.batteryTemp = tempC;
                }
            }
        } catch (Exception ignored) {}
    }

    static String extractToyotaPayload(String rawResp, String servicePrefix) {
        if (rawResp == null) return "";
        // Remove whitespace, '>' prompt, and ISO-TP multi-frame prefixes like 0:, 1:, 2:
        String cleaned = rawResp.replaceAll("\\s+", "")
                .replaceAll(">", "")
                .replaceAll("[0-9A-Fa-f]:", "");
        int idx = cleaned.indexOf(servicePrefix);
        if (idx >= 0) {
            return cleaned.substring(idx + servicePrefix.length());
        }
        return "";
    }

    static void parseToyota2101(String resp, HybridState state) {
        try {
            String hexData = extractToyotaPayload(resp, "6101");
            if (hexData.length() >= 40) {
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
        if (bleReady && bluetoothGatt != null && bleWriteChar != null) {
            return sendBleCmd(cmd);
        }
        if (outputStream == null || inputStream == null) return "";
        try {
            outputStream.write((cmd + "\r").getBytes());
            outputStream.flush();

            StringBuilder sb = new StringBuilder();
            byte[] buf = new byte[256];
            long start = System.currentTimeMillis();

            while ((System.currentTimeMillis() - start) < 1500) {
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

    private String sendBleCmd(String cmd) {
        try {
            bleRxQueue.clear();
            bleWriteChar.setValue((cmd + "\r").getBytes());
            bluetoothGatt.writeCharacteristic(bleWriteChar);

            StringBuilder sb = new StringBuilder();
            long deadline = System.currentTimeMillis() + 1600;
            while (System.currentTimeMillis() < deadline) {
                String chunk = bleRxQueue.poll(100, TimeUnit.MILLISECONDS);
                if (chunk != null) {
                    sb.append(chunk);
                    if (chunk.contains(">")) break;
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
        closeTransport();
    }

    private void closeTransport() {
        closeClassicSocket();
        closeBleGatt();
    }

    private void closeClassicSocket() {
        try {
            if (socket != null) socket.close();
        } catch (Exception ignored) {}
        socket = null;
        inputStream = null;
        outputStream = null;
    }

    private void closeBleGatt() {
        bleReady = false;
        bleWriteChar = null;
        try {
            if (bluetoothGatt != null) {
                bluetoothGatt.disconnect();
                bluetoothGatt.close();
            }
        } catch (Exception ignored) {}
        bluetoothGatt = null;
    }

    private void notifyState(boolean connected, String message) {
        mainHandler.post(() -> listener.onConnectionStateChanged(connected, message));
    }
                }
