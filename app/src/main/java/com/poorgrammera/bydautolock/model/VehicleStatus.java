package com.poorgrammera.bydautolock.model;

/**
 * BYD 차량의 상태 데이터를 안전하게 담기 위한 순수 자바 객체(POJO)입니다.
 * Android 환경에서 ViewModel에 담기 적합하도록 가볍게 설계되었습니다.
 */
public class VehicleStatus {
    
    // 배터리 잔량 (%)
    private int batteryPercentage;
    
    // 주행 가능 거리 (km)
    private double drivingRange;
    
    // 차량 잠금 상태 (true: 잠김, false: 열림)
    private boolean isLocked;
    
    // 현재 에어컨/히터 켜짐 여부
    private boolean isClimateOn;

    // 실내 온도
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
                "°C}";
    }
}

