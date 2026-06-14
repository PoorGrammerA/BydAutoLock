package com.poorgrammera.bydautolock.model;

/**
 * BYD 李⑤웾???곕퉬 諛??먮꼫吏 ?뚮퉬 ?뺣낫瑜??대뒗 ?곗씠??紐⑤뜽 ?대옒?ㅼ엯?덈떎.
 */
public class EnergyConsumption {
    private double odometer;             // totalMileage (km)
    private double instantPower;         // gl (W)
    private String avgEnergyConsumption; // energyConsumption / totalEnergy (e.g. "14.2 kWh/100km")
    private String recent50kmEnergy;    // recent50kmEnergy

    public EnergyConsumption() {}

    public double getOdometer() { return odometer; }
    public void setOdometer(double odometer) { this.odometer = odometer; }

    public double getInstantPower() { return instantPower; }
    public void setInstantPower(double instantPower) { this.instantPower = instantPower; }

    public String getAvgEnergyConsumption() { return avgEnergyConsumption; }
    public void setAvgEnergyConsumption(String avgEnergyConsumption) { this.avgEnergyConsumption = avgEnergyConsumption; }

    public String getRecent50kmEnergy() { return recent50kmEnergy; }
    public void setRecent50kmEnergy(String recent50kmEnergy) { this.recent50kmEnergy = recent50kmEnergy; }

    @Override
    public String toString() {
        return "EnergyConsumption{" +
                "odometer=" + odometer +
                "km, instantPower=" + instantPower +
                "W, avgConsumption='" + avgEnergyConsumption + '\'' +
                ", recent50km='" + recent50kmEnergy + '\'' +
                '}';
    }
}

