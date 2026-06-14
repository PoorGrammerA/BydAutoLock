package com.poorgrammera.bydautolock.model;

/**
 * BYD 李⑤웾??GPS ?꾩튂 ?뺣낫瑜??대뒗 ?곗씠??紐⑤뜽 ?대옒?ㅼ엯?덈떎.
 */
public class GpsInfo {
    private double latitude;
    private double longitude;
    private double speed;     // km/h
    private double direction; // 0-360 degrees
    private long timestamp;

    public GpsInfo() {}

    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }

    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }

    public double getSpeed() { return speed; }
    public void setSpeed(double speed) { this.speed = speed; }

    public double getDirection() { return direction; }
    public void setDirection(double direction) { this.direction = direction; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    @Override
    public String toString() {
        return "GpsInfo{" +
                "latitude=" + latitude +
                ", longitude=" + longitude +
                ", speed=" + speed +
                "km/h, direction=" + direction +
                "째, timestamp=" + timestamp +
                '}';
    }
}

