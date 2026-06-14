package com.poorgrammera.bydautolock.model;

/**
 * BYD 李⑤웾???곹깭 ?곗씠?곕? ?덉쟾?섍쾶 ?닿린 ?꾪븳 ?쒖닔 ?먮컮 媛앹껜(POJO)?낅땲??
 * Android ?섍꼍?먯꽌 ViewModel???닿린 ?곹빀?섎룄濡?媛蹂띻쾶 ?ㅺ퀎?섏뿀?듬땲??
 */
public class VehicleStatus {
    
    // 諛고꽣由??붾웾 (%)
    private int batteryPercentage;
    
    // 二쇳뻾 媛??嫄곕━ (km)
    private double drivingRange;
    
    // 李⑤웾 ?좉툑 ?곹깭 (true: ?좉?, false: ?대┝)
    private boolean isLocked;
    
    // ?꾩옱 ?먯뼱而??덊꽣 耳쒖쭚 ?щ?
    private boolean isClimateOn;

    // ?ㅻ궡 ?⑤룄
    private double interiorTemperature;

    // Driving State Indicators
    private int powerGear = -1; // -1: Unknown, 1: OFF, 3: ON
    private int epb = -1;       // -1: Unknown, 0: Released, 1: Engaged
    private double speed = 0.0; // km/h

    public VehicleStatus() {
        // Default constructor
    }

    public int getBatteryPercentage() {
        return batteryPercentage;
    }

    public void setBatteryPercentage(int batteryPercentage) {
        this.batteryPercentage = batteryPercentage;
    }

    public double getDrivingRange() {
        return drivingRange;
    }

    public void setDrivingRange(double drivingRange) {
        this.drivingRange = drivingRange;
    }

    public boolean isLocked() {
        return isLocked;
    }

    public void setLocked(boolean locked) {
        this.isLocked = locked;
    }

    public boolean isClimateOn() {
        return isClimateOn;
    }

    public void setClimateOn(boolean climateOn) {
        this.isClimateOn = climateOn;
    }

    public double getInteriorTemperature() {
        return interiorTemperature;
    }

    public void setInteriorTemperature(double interiorTemperature) {
        this.interiorTemperature = interiorTemperature;
    }

    public int getPowerGear() {
        return powerGear;
    }

    public void setPowerGear(int powerGear) {
        this.powerGear = powerGear;
    }

    public int getEpb() {
        return epb;
    }

    public void setEpb(int epb) {
        this.epb = epb;
    }

    public double getSpeed() {
        return speed;
    }

    public void setSpeed(double speed) {
        this.speed = speed;
    }

    /**
     * Determines if the vehicle is likely in a driving or drive-ready state.
     * Uses powerGear (3 = ON) and speed (> 0).
     * Note: We no longer check epb == 0 alone, as a parked vehicle with EPB released 
     * should not block proximity lock/unlock actions.
     */
    public boolean isDrivingState() {
        return (powerGear == 3) || (speed > 0.0);
    }

    @Override
    public String toString() {
        return "VehicleStatus{" +
                "batteryPercentage=" + batteryPercentage +
                "%, drivingRange=" + drivingRange +
                "km, isLocked=" + isLocked +
                ", isClimateOn=" + isClimateOn +
                ", interiorTemp=" + interiorTemperature +
                "째C}";
    }
}

