package com.poorgrammera.bydautolock.model;

/**
 * BYD 李⑤웾??異⑹쟾 ?곹깭 ?뺣낫瑜??대뒗 ?곗씠??紐⑤뜽 ?대옒?ㅼ엯?덈떎.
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
     * ?꾩땐源뚯? ?⑥? ?쒓컙??遺??⑥쐞濡??섏궛?섏뿬 諛섑솚?⑸땲??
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

