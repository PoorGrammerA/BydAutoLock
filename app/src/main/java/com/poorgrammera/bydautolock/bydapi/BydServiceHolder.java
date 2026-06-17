package com.poorgrammera.bydautolock.bydapi;

/**
 * BydVehicleService와 제어 PIN을 Activity 간 공유하기 위한 싱글톤 저장 클래스입니다.
 */
public class BydServiceHolder {
    private static BydVehicleService instance;
    private static String controlPin;
    private static String username;
    private static String password;

    public static synchronized BydVehicleService getInstance() {
        if (instance == null) {
            instance = new BydVehicleService(BydConfig.korea());
        }
        return instance;
    }

    public static synchronized void init(BydConfig config) {
        instance = new BydVehicleService(config);
    }

    public static void setControlPin(String pin) {
        controlPin = pin;
    }

    public static String getControlPin() {
        return controlPin;
    }

    public static void setCredentials(String user, String pwd) {
        username = user;
        password = pwd;
    }

    public static String getUsername() {
        return username;
    }

    public static String getPassword() {
        return password;
    }
}

