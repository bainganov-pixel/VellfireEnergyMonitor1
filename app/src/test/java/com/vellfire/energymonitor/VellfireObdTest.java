package com.vellfire.energymonitor;

import org.junit.Test;
import static org.junit.Assert.*;

public class VellfireObdTest {

    @Test
    public void testParseRpm_validAndInvalid() {
        // 0FA0 hex = 4000 -> 4000 / 4 = 1000 RPM
        assertEquals(1000, ObdManager.parseRpm("410C0FA0>"));
        // 0000 hex = 0 RPM
        assertEquals(0, ObdManager.parseRpm("410C0000"));
        // Invalid / NODATA
        assertEquals(-1, ObdManager.parseRpm("NODATA"));
        assertEquals(-1, ObdManager.parseRpm(""));
    }

    @Test
    public void testParseSpeed_validAndInvalid() {
        // 3C hex = 60 km/h
        assertEquals(60, ObdManager.parseSpeed("410D3C>"));
        // 00 hex = 0 km/h
        assertEquals(0, ObdManager.parseSpeed("410D00"));
        // Invalid
        assertEquals(-1, ObdManager.parseSpeed("SEARCHING..."));
    }

    @Test
    public void testParseToyota2101_batteryTelemetry() {
        HybridState state = new HybridState();
        // Construct mock Toyota 6101 response:
        // hexData starts after "6101":
        // bytes 0..7   (chars 0..8):   "00000000"
        // bytes 8..11  (chars 8..12):  "0B49" -> 2889 / 10.0 = 288.9 V
        // bytes 12..15 (chars 12..16): "8072" -> (32882 - 32768) / 10.0 = +11.4 A
        // bytes 16..23 (chars 16..24): "00000000"
        // bytes 24..25 (chars 24..26): "5D"   -> 93 * 0.5 = 46.5% SOC
        // padding to >= 40 chars
        String mockResp = "6101" + "00000000" + "0B49" + "8072" + "00000000" + "5D" + "00000000000000";

        ObdManager.parseToyota2101(mockResp, state);

        assertEquals(288.9, state.voltage, 0.01);
        assertEquals(11.4, state.current, 0.01);
        assertEquals(46.5, state.soc, 0.01);
    }

    @Test
    public void testHybridFlow_evDriveAndRegeneration() {
        HybridState state = new HybridState();

        // 1. Pure EV Drive: speed 35, rpm 0, positive current
        state.speed = 35;
        state.rpm = 0;
        state.current = 15.0;
        ObdManager.computeHybridFlow(state);
        assertEquals(HybridState.Mode.EV_DRIVE, state.mode);

        // 2. Regeneration while braking (engine off, negative current!)
        state.speed = 30;
        state.rpm = 0;
        state.current = -18.5;
        ObdManager.computeHybridFlow(state);
        assertEquals(HybridState.Mode.REGENERATION, state.mode);
    }

    @Test
    public void testHybridFlow_engineAssistAndChargingIdle() {
        HybridState state = new HybridState();

        // 1. Hybrid Assist: high RPM + moving
        state.speed = 65;
        state.rpm = 2100;
        state.current = 30.0;
        ObdManager.computeHybridFlow(state);
        assertEquals(HybridState.Mode.HYBRID_ASSIST, state.mode);

        // 2. Charging at idle: stopped + engine running
        state.speed = 0;
        state.rpm = 1150;
        ObdManager.computeHybridFlow(state);
        assertEquals(HybridState.Mode.CHARGING_IDLE, state.mode);
        assertTrue(state.current < 0);
    }

    @Test
    public void testPowerKwCalculation() {
        HybridState state = new HybridState();
        state.voltage = 290.0;
        state.current = 10.0;
        assertEquals(2.9, state.getPowerKw(), 0.001);

        state.current = -20.0;
        assertEquals(-5.8, state.getPowerKw(), 0.001);
    }
}
