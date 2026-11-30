package com.vellfire.energymonitor;

public class HybridState {

    public enum Mode {
        STOPPED("ГОТОВ / СТОЯНКА"),
        EV_DRIVE("ЭЛЕКТРОТЯГА (EV)"),
        ENGINE_DRIVE("ДВИЖЕНИЕ НА ДВС"),
        HYBRID_ASSIST("РАЗГОН: ДВС + ЭЛЕКТРОМОТОР"),
        CHARGING_IDLE("ЗАРЯД ВВБ ОТ ДВС"),
        REGENERATION("РЕКУПЕРАЦИЯ (ТОРМОЖЕНИЕ)");

        private final String title;

        Mode(String title) {
            this.title = title;
        }

        public String getTitle() {
            return title;
        }
    }

    public Mode mode = Mode.EV_DRIVE;
    public double soc = 46.5;          // % State of Charge
    public double voltage = 288.9;     // V
    public double current = 11.4;      // A (positive = discharge, negative = charge)
    public int rpm = 0;                // Engine RPM
    public int speed = 0;              // km/h
    public double batteryTemp = 24.5;  // °C
    public boolean isConnected = false;
    public boolean isDemoMode = true;

    public HybridState() {
    }

    public double getPowerKw() {
        return (voltage * current) / 1000.0;
    }
}
