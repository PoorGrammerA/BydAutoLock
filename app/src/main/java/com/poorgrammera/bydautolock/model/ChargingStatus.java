package com.poorgrammera.bydautolock.model;

/**
 * BYD 차량의 충전 상태 정보를 담는 데이터 모델 클래스입니다.
 */
public class ChargingStatus {
    private boolean isCharging;
    private boolean isConnected;
    private int remainingHours;
    private int remainingMinutes;
    private double chargeRate; // kW
    private int batteryPercentage;

    public ChargingStatus() {}

    public boolean isCharging() { return isCharging; }
    public void setCharging(boolean charging) { isCharging = charging; }

    public boolean isConnected() { return isConnected; }
    public void setConnected(boolean connected) { isConnected = connected; }

    public int getRemainingHours() { return remainingHours; }
    public void setRemainingHours(int remainingHours) { this.remainingHours = remainingHours; }

    public int getRemainingMinutes() { return remainingMinutes; }
    public void setRemainingMinutes(int remainingMinutes) { this.remainingMinutes = remainingMinutes; }

    public double getChargeRate() { return chargeRate; }
    public void setChargeRate(double chargeRate) { this.chargeRate = chargeRate; }

    public int getBatteryPercentage() { return batteryPercentage; }
    public void setBatteryPercentage(int batteryPercentage) { this.batteryPercentage = batteryPercentage; }

    /**
     * 완충까지 남은 시간을 분 단위로 환산하여 반환합니다.
     */
    public int getTimeToFullMinutes() {
        if (remainingHours < 0 || remainingMinutes < 0) return -1;
        return remainingHours * 60 + remainingMinutes;
    }

    @Override
    public String toString() {
        return "ChargingStatus{" +
                "isCharging=" + isCharging +
                ", isConnected=" + isConnected +
                ", remainingTime=" + remainingHours +
                "h " + remainingMinutes +
                "m, chargeRate=" + chargeRate +
                "kW, battery=" + batteryPercentage +
                "%}";
    }
}

