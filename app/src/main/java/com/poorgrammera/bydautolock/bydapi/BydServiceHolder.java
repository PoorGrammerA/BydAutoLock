package com.poorgrammera.bydautolock.bydapi;

/**
 * BydVehicleService? ?쒖뼱 PIN??Activity 媛?怨듭쑀?섍린 ?꾪븳 ?깃???????대옒?ㅼ엯?덈떎.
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

