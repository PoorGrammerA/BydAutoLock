package com.poorgrammera.bydautolock.model;

/**
 * BYD 李⑤웾??怨듭“ ?μ튂(HVAC) ?곹깭 ?뺣낫瑜??대뒗 ?곗씠??紐⑤뜽 ?대옒?ㅼ엯?덈떎.
 */
public class HvacStatus {
    private double interiorTemperature; // tempInCar (째C)
    private double exteriorTemperature; // tempOutCar (째C)
    private double targetTemperature;    // mainSettingTempNew (째C)
    private boolean isAcOn;             // status == 1
    private int windLevel;              // windPosition (0-7)
    private int cycleMode;              // cycleChoice (1=external, 2=internal)
    private int airConditioningMode;    // airConditioningMode (1=AUTO, 2=MANUAL)

    public HvacStatus() {}

    public double getInteriorTemperature() { return interiorTemperature; }
    public void setInteriorTemperature(double interiorTemperature) { this.interiorTemperature = interiorTemperature; }

    public double getExteriorTemperature() { return exteriorTemperature; }
    public void setExteriorTemperature(double exteriorTemperature) { this.exteriorTemperature = exteriorTemperature; }

    public double getTargetTemperature() { return targetTemperature; }
    public void setTargetTemperature(double targetTemperature) { this.targetTemperature = targetTemperature; }

    public boolean isAcOn() { return isAcOn; }
    public void setAcOn(boolean acOn) { isAcOn = acOn; }

    public int getWindLevel() { return windLevel; }
    public void setWindLevel(int windLevel) { this.windLevel = windLevel; }

    public int getCycleMode() { return cycleMode; }
    public void setCycleMode(int cycleMode) { this.cycleMode = cycleMode; }

    public int getAirConditioningMode() { return airConditioningMode; }
    public void setAirConditioningMode(int airConditioningMode) { this.airConditioningMode = airConditioningMode; }

    @Override
    public String toString() {
        return "HvacStatus{" +
                "interiorTemp=" + interiorTemperature +
                "째C, exteriorTemp=" + exteriorTemperature +
                "째C, targetTemp=" + targetTemperature +
                "째C, isAcOn=" + isAcOn +
                ", windLevel=" + windLevel +
                ", cycleMode=" + (cycleMode == 2 ? "INTERNAL" : "EXTERNAL") +
                ", airConditioningMode=" + (airConditioningMode == 1 ? "AUTO" : (airConditioningMode == 2 ? "MANUAL" : "UNKNOWN")) +
                '}';
    }
}

