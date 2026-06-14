package com.poorgrammera.bydautolock.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * BYD 李⑤웾???쒗듃 ?댁꽑/?듯뭾 諛??ㅽ떚?대쭅 ???댁꽑???먭꺽 ?쒖뼱?????ъ슜?섎뒗 ?뚮씪誘명꽣 紐⑤뜽 ?대옒?ㅼ엯?덈떎.
 */
public class SeatClimateParams {
    private String chairType; // "1"=driver, "2"=copilot, "5"=steering wheel
    private int remoteMode = 1;

    private int mainHeat = 3;             // 1=high, 2=low, 3=off, 0=N/A
    private int mainVentilation = 0;      // 1=high, 2=low, 3=off, 0=N/A
    private int copilotHeat = 3;
    private int copilotVentilation = 0;
    private int lrSeatHeatState = 0;
    private int lrSeatVentilationState = 0;
    private int rrSeatHeatState = 0;
    private int rrSeatVentilationState = 0;
    private int steeringWheelHeatState = 3; // 1=on, 3=off

    public SeatClimateParams() {}

    /**
     * ?댁쟾???댁꽑/?듯뭾 ?ㅼ젙 鍮뚮뜑
     */
    public static SeatClimateParams driver(int heatLevel, int ventLevel) {
        SeatClimateParams params = new SeatClimateParams();
        params.chairType = "1";
        params.mainHeat = heatLevel;
        params.mainVentilation = ventLevel;
        return params;
    }

    /**
     * 議곗닔???댁꽑/?듯뭾 ?ㅼ젙 鍮뚮뜑
     */
    public static SeatClimateParams copilot(int heatLevel, int ventLevel) {
        SeatClimateParams params = new SeatClimateParams();
        params.chairType = "2";
        params.copilotHeat = heatLevel;
        params.copilotVentilation = ventLevel;
        return params;
    }

    /**
     * ?ㅽ떚?대쭅 ???댁꽑 ?ㅼ젙 鍮뚮뜑
     */
    public static SeatClimateParams steeringWheel(boolean on) {
        SeatClimateParams params = new SeatClimateParams();
        params.chairType = "5";
        params.steeringWheelHeatState = on ? 1 : 3;
        return params;
    }

    public String getChairType() { return chairType; }
    public void setChairType(String chairType) { this.chairType = chairType; }

    public int getRemoteMode() { return remoteMode; }
    public void setRemoteMode(int remoteMode) { this.remoteMode = remoteMode; }

    public int getMainHeat() { return mainHeat; }
    public void setMainHeat(int mainHeat) { this.mainHeat = mainHeat; }

    public int getMainVentilation() { return mainVentilation; }
    public void setMainVentilation(int mainVentilation) { this.mainVentilation = mainVentilation; }

    public int getCopilotHeat() { return copilotHeat; }
    public void setCopilotHeat(int copilotHeat) { this.copilotHeat = copilotHeat; }

    public int getCopilotVentilation() { return copilotVentilation; }
    public void setCopilotVentilation(int copilotVentilation) { this.copilotVentilation = copilotVentilation; }

    public int getLrSeatHeatState() { return lrSeatHeatState; }
    public void setLrSeatHeatState(int lrSeatHeatState) { this.lrSeatHeatState = lrSeatHeatState; }

    public int getLrSeatVentilationState() { return lrSeatVentilationState; }
    public void setLrSeatVentilationState(int lrSeatVentilationState) { this.lrSeatVentilationState = lrSeatVentilationState; }

    public int getRrSeatHeatState() { return rrSeatHeatState; }
    public void setRrSeatHeatState(int rrSeatHeatState) { this.rrSeatHeatState = rrSeatHeatState; }

    public int getRrSeatVentilationState() { return rrSeatVentilationState; }
    public void setRrSeatVentilationState(int rrSeatVentilationState) { this.rrSeatVentilationState = rrSeatVentilationState; }

    public int getSteeringWheelHeatState() { return steeringWheelHeatState; }
    public void setSteeringWheelHeatState(int steeringWheelHeatState) { this.steeringWheelHeatState = steeringWheelHeatState; }

    /**
     * API ?꾩넚??理쒖쟻?붾맂 Map 援ъ“濡?蹂?섑빀?덈떎.
     */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        if (chairType != null) map.put("chairType", chairType);
        map.put("remoteMode", remoteMode);
        map.put("mainHeat", mainHeat);
        map.put("mainVentilation", mainVentilation);
        map.put("copilotHeat", copilotHeat);
        map.put("copilotVentilation", copilotVentilation);
        map.put("lrSeatHeatState", lrSeatHeatState);
        map.put("lrSeatVentilationState", lrSeatVentilationState);
        map.put("rrSeatHeatState", rrSeatHeatState);
        map.put("rrSeatVentilationState", rrSeatVentilationState);
        map.put("steeringWheelHeatState", steeringWheelHeatState);
        return map;
    }
}

