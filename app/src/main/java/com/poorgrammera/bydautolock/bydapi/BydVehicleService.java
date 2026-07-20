package com.poorgrammera.bydautolock.bydapi;

import com.poorgrammera.bydautolock.bydapi.crypto.BangcleCodec;
import com.poorgrammera.bydautolock.model.*;
import okhttp3.*;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * BYD 차량 제어 및 상태 조회를 담당하는 핵심 서비스 클래스입니다.
 */
public class BydVehicleService {

    private final OkHttpClient httpClient;
    private final BangcleCodec bangcleCodec;
    private final BydConfig config;
    
    private String userId;
    private String signToken;
    private String encryToken;

    private final Map<String, String> deviceProfile = new HashMap<>();
    private boolean debug = false;

    public BydVehicleService(BydConfig config) {
        this.httpClient = new OkHttpClient();
        this.bangcleCodec = new BangcleCodec();
        this.config = config;
        
        // 기기 정보 설정 (Python pyBYD 기본값과 일치시킴)
        deviceProfile.put("ostype", "and");
        deviceProfile.put("imei", "BANGCLE01234");
        deviceProfile.put("mac", "00:00:00:00:00:00");
        deviceProfile.put("model", "POCO F1");
        deviceProfile.put("sdk", "35");
        deviceProfile.put("mod", "Xiaomi");
        deviceProfile.put("imeiMD5", "00000000000000000000000000000000"); // login 시 username의 MD5로 쓰이는듯
        deviceProfile.put("mobileBrand", "XIAOMI");
        deviceProfile.put("mobileModel", "POCO F1");
        deviceProfile.put("deviceType", "0");
        deviceProfile.put("networkType", "wifi");
        deviceProfile.put("osType", "15");
        deviceProfile.put("osVersion", "35");
        deviceProfile.put("appInnerVersion", "322");
        deviceProfile.put("appVersion", "3.2.2");
    }

    public void setDebug(boolean debug) { this.debug = debug; }

    private void logDebug(String tag, String message) {
        if (debug) System.out.println("[DEBUG][" + tag + "] " + message);
    }

    public interface SessionListener {
        void onSessionUpdated(String userId, String signToken, String encryToken);
        void onSessionExpired();
    }

    private SessionListener sessionListener;

    public void setSessionListener(SessionListener listener) {
        this.sessionListener = listener;
    }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getSignToken() { return signToken; }
    public void setSignToken(String signToken) { this.signToken = signToken; }
    public String getEncryToken() { return encryToken; }
    public void setEncryToken(String encryToken) { this.encryToken = encryToken; }

    /**
     * Map의 순서가 보장된 컴팩트한 JSON 문자열로 변환합니다. (checkcode 계산용)
     */
    private String toSortedJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (!first) sb.append(",");
            sb.append("\"").append(entry.getKey()).append("\":");
            Object val = entry.getValue();
            if (val == null) {
                sb.append("null");
            } else if (val instanceof String) {
                String escaped = ((String) val).replace("\\", "\\\\").replace("\"", "\\\"");
                sb.append("\"").append(escaped).append("\"");
            } else {
                sb.append(val);
            }
            first = false;
        }
        sb.append("}");
        return sb.toString();
    }

    public boolean isLoggedIn() { return signToken != null && !signToken.isEmpty(); }

    private Map<String, Object> buildInnerBaseMap(String vin, String requestSerial) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("deviceType", deviceProfile.get("deviceType"));
        map.put("imeiMD5", deviceProfile.get("imeiMD5"));
        map.put("networkType", deviceProfile.get("networkType"));
        map.put("random", CryptoUtils.md5Hex(String.valueOf(Math.random())).toUpperCase().substring(0, 16));
        map.put("timeStamp", String.valueOf(System.currentTimeMillis()));
        map.put("version", deviceProfile.get("appInnerVersion"));
        if (vin != null) map.put("vin", vin);
        if (requestSerial != null) map.put("requestSerial", requestSerial);
        return map;
    }

    private void postTokenSecure(String endpoint, Map<String, Object> innerMap, String vin, BydApiCallback<JSONObject> callback) {
        try {
            long nowMs = System.currentTimeMillis();
            String reqTimestamp = String.valueOf(nowMs);
            String innerJson = toSortedJson(innerMap);
            String encryData = CryptoUtils.aesEncryptHex(innerJson, CryptoUtils.md5Hex(encryToken));

            Map<String, String> signFields = new HashMap<>();
            for (String key : innerMap.keySet()) signFields.put(key, innerMap.get(key).toString());
            signFields.put("countryCode", config.getCountryCode());
            signFields.put("identifier", userId);
            signFields.put("imeiMD5", deviceProfile.get("imeiMD5"));
            signFields.put("language", config.getLanguage());
            signFields.put("reqTimestamp", reqTimestamp);
            
            String sign = CryptoUtils.sha1Mixed(CryptoUtils.buildSignString(signFields, CryptoUtils.md5Hex(signToken)));

            Map<String, Object> outerMap = new LinkedHashMap<>();
            outerMap.put("countryCode", config.getCountryCode());
            outerMap.put("encryData", encryData);
            outerMap.put("identifier", userId);
            outerMap.put("imeiMD5", deviceProfile.get("imeiMD5"));
            outerMap.put("language", config.getLanguage());
            outerMap.put("reqTimestamp", reqTimestamp);
            outerMap.put("sign", sign);
            outerMap.put("ostype", deviceProfile.get("ostype"));
            outerMap.put("imei", deviceProfile.get("imei"));
            outerMap.put("mac", deviceProfile.get("mac"));
            outerMap.put("model", deviceProfile.get("model"));
            outerMap.put("sdk", deviceProfile.get("sdk"));
            outerMap.put("mod", deviceProfile.get("mod"));
            outerMap.put("serviceTime", reqTimestamp);
            
            String outerJsonNoCheck = toSortedJson(outerMap);
            String checkcode = CryptoUtils.computeCheckcode(outerJsonNoCheck); // 기존 인증 유지
            outerMap.put("checkcode", checkcode);
            String finalOuterJson = toSortedJson(outerMap);

            String encodedRequest = bangcleCodec.encodeEnvelope(finalOuterJson);
            JSONObject bangcleWrap = new JSONObject();
            bangcleWrap.put("request", encodedRequest);

            RequestBody body = RequestBody.create(bangcleWrap.toString(), MediaType.parse("application/json; charset=utf-8"));
            Request request = new Request.Builder().url(config.getBaseUrl() + endpoint).post(body).build();

            httpClient.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) { callback.onError("네트워크 오류", e); }

                @Override
                public void onResponse(Call call, Response response) throws IOException {
                    try {
                        String rawResp = response.body().string();
                        JSONObject bodyJson = new JSONObject(rawResp);
                        String encodedResponse = bodyJson.getString("response");
                        String decodedText = bangcleCodec.decodeEnvelope(encodedResponse).trim();
                        if (decodedText.startsWith("F{") || decodedText.startsWith("F[")) decodedText = decodedText.substring(1);
                        logDebug("RESP_DECODED", decodedText);
                        
                        JSONObject outerResp = new JSONObject(decodedText);
                        String resCode = outerResp.optString("code", "0");
                        if (!"0".equals(resCode)) {
                            if ("1002".equals(resCode) || "1005".equals(resCode) || "1010".equals(resCode)) {
                                logDebug("SESSION_EXPIRED", "Session expired (code: " + resCode + "). Attempting silent re-login...");
                                attemptSilentReLogin(endpoint, innerMap, vin, callback);
                                return;
                            }
                            callback.onError("서버 오류: " + outerResp.optString("message") + " (" + resCode + ")", null);
                            return;
                        }

                        String respondData = outerResp.optString("respondData");
                        if (respondData.isEmpty()) {
                            callback.onSuccess(outerResp);
                        } else {
                            String innerText = CryptoUtils.aesDecryptUtf8(respondData, CryptoUtils.md5Hex(encryToken));
                            logDebug("RESP_INNER", innerText);
                            if (innerText.startsWith("[")) {
                                JSONObject wrapper = new JSONObject();
                                wrapper.put("list", new JSONArray(innerText));
                                callback.onSuccess(wrapper);
                            } else {
                                callback.onSuccess(new JSONObject(innerText));
                            }
                        }
                    } catch (Exception e) { callback.onError("응답 처리 중 예외", e); }
                }
            });
        } catch (Exception e) { callback.onError("요청 생성 오류", e); }
    }

    private void attemptSilentReLogin(final String endpoint, final Map<String, Object> innerMap, final String vin, final BydApiCallback<JSONObject> callback) {
        String user = BydServiceHolder.getUsername();
        String pwd = BydServiceHolder.getPassword();
        if (user == null || user.isEmpty() || pwd == null || pwd.isEmpty()) {
            logDebug("SESSION_EXPIRED", "No credentials stored. Re-login failed.");
            if (sessionListener != null) {
                sessionListener.onSessionExpired();
            }
            callback.onError("세션 만료 (자동 로그인 정보 없음)", null);
            return;
        }

        login(user, pwd, new BydApiCallback<String>() {
            @Override
            public void onSuccess(String newUserId) {
                logDebug("SESSION_EXPIRED", "Silent re-login successful! Retrying original request: " + endpoint);
                if (sessionListener != null) {
                    sessionListener.onSessionUpdated(newUserId, signToken, encryToken);
                }
                postTokenSecure(endpoint, innerMap, vin, callback);
            }

            @Override
            public void onError(String msg, Exception e) {
                logDebug("SESSION_EXPIRED", "Silent re-login failed: " + msg);
                if (sessionListener != null) {
                    sessionListener.onSessionExpired();
                }
                callback.onError("세션 만료 및 자동 로그인 실패: " + msg, e);
            }
        });
    }

    public void login(String username, String password, BydApiCallback<String> callback) {
        try {
            // imeiMD5를 username의 MD5 해시로 동적 설정 (pyBYD 기본 동작)
            String derivedImeiMD5 = CryptoUtils.md5Hex(username);
            deviceProfile.put("imeiMD5", derivedImeiMD5);

            long nowMs = System.currentTimeMillis();
            String reqTimestamp = String.valueOf(nowMs);
            String randomHex = CryptoUtils.md5Hex(String.valueOf(Math.random())).toUpperCase().substring(0, 32);

            Map<String, Object> innerMap = new LinkedHashMap<>();
            innerMap.put("agreeStatus", "0");
            innerMap.put("agreementType", "[1,2]");
            innerMap.put("appInnerVersion", deviceProfile.get("appInnerVersion"));
            innerMap.put("appVersion", deviceProfile.get("appVersion"));
            innerMap.put("deviceName", deviceProfile.get("mobileBrand") + " " + deviceProfile.get("mobileModel"));
            innerMap.put("deviceType", deviceProfile.get("deviceType"));
            innerMap.put("imeiMD5", deviceProfile.get("imeiMD5"));
            innerMap.put("isAuto", "0");
            innerMap.put("mobileBrand", deviceProfile.get("mobileBrand"));
            innerMap.put("mobileModel", deviceProfile.get("mobileModel"));
            innerMap.put("networkType", deviceProfile.get("networkType"));
            innerMap.put("osType", deviceProfile.get("osType"));
            innerMap.put("osVersion", deviceProfile.get("osVersion"));
            innerMap.put("random", randomHex);
            innerMap.put("softType", "1");
            innerMap.put("timeStamp", reqTimestamp);
            innerMap.put("timeZone", config.getTimeZone());
            
            String innerJson = toSortedJson(innerMap);
            String loginKey = CryptoUtils.pwdLoginKey(password);
            String encryData = CryptoUtils.aesEncryptHex(innerJson, loginKey);

            Map<String, String> signFields = new HashMap<>();
            for (String key : innerMap.keySet()) signFields.put(key, innerMap.get(key).toString());
            signFields.put("appName", "pyBYD+0.1.dev2+ge0a1f5e27");
            signFields.put("countryCode", config.getCountryCode());
            signFields.put("functionType", "pwdLogin");
            signFields.put("identifier", username);
            signFields.put("identifierType", "0");
            signFields.put("language", config.getLanguage());
            signFields.put("reqTimestamp", reqTimestamp);
            
            String sign = CryptoUtils.sha1Mixed(CryptoUtils.buildSignString(signFields, CryptoUtils.md5Hex(password)));

            Map<String, Object> outerMap = new LinkedHashMap<>();
            outerMap.put("appName", "pyBYD+0.1.dev2+ge0a1f5e27");
            outerMap.put("countryCode", config.getCountryCode());
            outerMap.put("encryData", encryData);
            outerMap.put("functionType", "pwdLogin");
            outerMap.put("identifier", username);
            outerMap.put("identifierType", "0");
            outerMap.put("imeiMD5", deviceProfile.get("imeiMD5"));
            outerMap.put("isAuto", "0");
            outerMap.put("language", config.getLanguage());
            outerMap.put("reqTimestamp", reqTimestamp);
            outerMap.put("sign", sign);
            outerMap.put("signKey", password);
            outerMap.put("ostype", deviceProfile.get("ostype"));
            outerMap.put("imei", deviceProfile.get("imei"));
            outerMap.put("mac", deviceProfile.get("mac"));
            outerMap.put("model", deviceProfile.get("model"));
            outerMap.put("sdk", deviceProfile.get("sdk"));
            outerMap.put("mod", deviceProfile.get("mod"));
            outerMap.put("serviceTime", reqTimestamp);
            
            String outerJsonNoCheck = toSortedJson(outerMap);
            String checkcode = CryptoUtils.computeCheckcode(outerJsonNoCheck);
            outerMap.put("checkcode", checkcode);
            String finalOuterJson = toSortedJson(outerMap);

            String encodedRequest = bangcleCodec.encodeEnvelope(finalOuterJson);
            JSONObject bangcleWrap = new JSONObject();
            bangcleWrap.put("request", encodedRequest);

            RequestBody body = RequestBody.create(bangcleWrap.toString(), MediaType.parse("application/json; charset=utf-8"));
            Request request = new Request.Builder().url(config.getBaseUrl() + "/app/account/login").post(body).build();

            httpClient.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) { callback.onError("로그인 네트워크 오류", e); }

                @Override
                public void onResponse(Call call, Response response) throws IOException {
                    try {
                        JSONObject bodyJson = new JSONObject(response.body().string());
                        String decoded = bangcleCodec.decodeEnvelope(bodyJson.getString("response")).trim();
                        if (decoded.startsWith("F{")) decoded = decoded.substring(1);
                        logDebug("LOGIN_RESP_DECODED", decoded);
                        
                        JSONObject outerResp = new JSONObject(decoded);
                        String resCode = outerResp.optString("code", "0");
                        if (!"0".equals(resCode)) {
                            callback.onError("로그인 실패: " + outerResp.optString("message") + " (" + resCode + ")", null);
                            return;
                        }

                        String innerText = CryptoUtils.aesDecryptUtf8(outerResp.getString("respondData"), loginKey);
                        logDebug("LOGIN_RESP_INNER", innerText);
                        
                        JSONObject innerResp = new JSONObject(innerText);
                        JSONObject token = innerResp.getJSONObject("token");
                        
                        userId = token.getString("userId");
                        signToken = token.getString("signToken");
                        encryToken = token.getString("encryToken");
                        
                        if (sessionListener != null) {
                            sessionListener.onSessionUpdated(userId, signToken, encryToken);
                        }
                        
                        callback.onSuccess(userId);
                    } catch (Exception e) { callback.onError("로그인 응답 처리 중 예외", e); }
                }
            });
        } catch (Exception e) { callback.onError("로그인 요청 생성 중 오류", e); }
    }

    public void fetchVehicleList(BydApiCallback<List<String>> callback) {
        postTokenSecure("/app/account/getAllListByUserId", buildInnerBaseMap(null, null), null, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject result) {
                try {
                    List<String> vins = new ArrayList<>();
                    JSONArray list = result.getJSONArray("list");
                    for (int i = 0; i < list.length(); i++) {
                        vins.add(list.getJSONObject(i).getString("vin"));
                    }
                    callback.onSuccess(vins);
                } catch (Exception e) {
                    callback.onError("차량 목록 파싱 오류", e);
                }
            }
            @Override
            public void onError(String msg, Exception e) { callback.onError(msg, e); }
        });
    }

    public void fetchVehicleStatus(String vin, BydApiCallback<VehicleStatus> callback) {
        Map<String, Object> innerMap = buildInnerBaseMap(vin, null);
        innerMap.put("energyType", "0");
        innerMap.put("tboxVersion", "3");

        postTokenSecure("/vehicleInfo/vehicle/vehicleRealTimeRequest", innerMap, vin, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject triggerResult) {
                String serial = triggerResult.optString("requestSerial");
                Map<String, Object> pollInnerMap = buildInnerBaseMap(vin, serial);
                pollInnerMap.put("energyType", "0");
                pollInnerMap.put("tboxVersion", "3");

                postTokenSecure("/vehicleInfo/vehicle/vehicleRealTimeResult", pollInnerMap, vin, new BydApiCallback<JSONObject>() {
                    @Override
                    public void onSuccess(JSONObject result) {
                        VehicleStatus status = new VehicleStatus();
                        
                        int battery = result.optInt("soc", 0);
                        if (battery == 0) {
                            battery = result.optInt("elecPercent", 0);
                        }
                        status.setBatteryPercentage(battery);

                        double range = result.optDouble("mileageEV", 0.0);
                        if (range == 0.0) {
                            range = result.optDouble("enduranceMileage", 0.0);
                        }
                        status.setDrivingRange(range);

                        // 개별 도어의 상태 판정 (1=UNLOCKED, 2=LOCKED, 0=UNAVAILABLE)
                        int lf = result.optInt("leftFrontDoorLock", 0);
                        int rf = result.optInt("rightFrontDoorLock", 0);
                        int lr = result.optInt("leftRearDoorLock", 0);
                        int rr = result.optInt("rightRearDoorLock", 0);
                        boolean hasAnyKnown = (lf != 0 || rf != 0 || lr != 0 || rr != 0);
                        boolean allLocked = (lf == 2 && rf == 2 && lr == 2 && rr == 2);
                        status.setLocked(hasAnyKnown && allLocked);

                        double temp = result.optDouble("interiorTemp", 0.0);
                        if (temp == 0.0) {
                            temp = result.optDouble("tempInCar", 0.0);
                        }
                        status.setInteriorTemperature(temp);

                        // Extract driving indicators
                        status.setPowerGear(result.optInt("powerGear", -1));
                        status.setEpb(result.optInt("epb", -1));
                        status.setSpeed(result.optDouble("speed", 0.0));
                        
                        // HVAC(에어컨) 실시간 상태 추가 조회 및 데이터 백업(온도 등)
                        fetchHvacStatusRaw(vin, new BydApiCallback<JSONObject>() {
                            @Override
                            public void onSuccess(JSONObject hvacResult) {
                                int hvacStatus = hvacResult.optInt("status", 0);
                                int acSwitch = hvacResult.optInt("acSwitch", 0);
                                status.setClimateOn(hvacStatus == 1 || hvacStatus == 2 || acSwitch == 1);

                                // 텔레메트리 온도가 0.0인 경우 getStatusNow의 실내 온도로 백업 (특이값 -129 제외)
                                double hvacTemp = hvacResult.optDouble("tempInCar", 0.0);
                                if (status.getInteriorTemperature() == 0.0 && hvacTemp != 0.0 && hvacTemp != -129.0) {
                                    status.setInteriorTemperature(hvacTemp);
                                }

                                callback.onSuccess(status);
                            }

                            @Override
                            public void onError(String msg, Exception e) {
                                status.setClimateOn(false);
                                callback.onSuccess(status);
                            }
                        });
                    }
                    @Override
                    public void onError(String msg, Exception e) { callback.onError(msg, e); }
                });
            }
            @Override
            public void onError(String msg, Exception e) { callback.onError(msg, e); }
        });
    }

    public void fetchHvacStatusRaw(String vin, BydApiCallback<JSONObject> callback) {
        Map<String, Object> innerMap = buildInnerBaseMap(vin, null);
        innerMap.put("airConditioningMode", "1");
        postTokenSecure("/control/getStatusNow", innerMap, vin, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject result) {
                try {
                    JSONObject target = result;
                    if (result.has("statusNow")) {
                        target = result.getJSONObject("statusNow");
                    }
                    callback.onSuccess(target);
                } catch (Exception e) {
                    callback.onError("공조 상태 파싱 오류", e);
                }
            }

            @Override
            public void onError(String msg, Exception e) {
                callback.onError(msg, e);
            }
        });
    }

    public void fetchHvacStatus(String vin, BydApiCallback<HvacStatus> callback) {
        fetchHvacStatusRaw(vin, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject target) {
                HvacStatus status = new HvacStatus();
                status.setInteriorTemperature(target.optDouble("tempInCar", 0.0));
                status.setExteriorTemperature(target.optDouble("tempOutCar", 0.0));
                
                double targetTemp = target.optDouble("mainSettingTempNew", 0.0);
                if (targetTemp == 0.0) {
                    double tempCode = target.optDouble("mainSettingTemp", 0.0);
                    if (tempCode > 0) {
                        if ("KR".equalsIgnoreCase(config.getCountryCode())) {
                            targetTemp = scaleToCelsiusKR((int) tempCode);
                        } else {
                            targetTemp = tempCode + 14.0;
                        }
                    }
                }
                status.setTargetTemperature(targetTemp);
                int hvacStatus = target.optInt("status", 0);
                int acSwitch = target.optInt("acSwitch", 0);
                status.setAcOn(hvacStatus == 1 || hvacStatus == 2 || acSwitch == 1);
                status.setWindLevel(target.optInt("windPosition", 0));
                status.setCycleMode(target.optInt("cycleChoice", 0));
                status.setAirConditioningMode(target.optInt("airConditioningMode", 0));
                callback.onSuccess(status);
            }

            @Override
            public void onError(String msg, Exception e) {
                callback.onError(msg, e);
            }
        });
    }

    public void fetchGpsInfo(String vin, BydApiCallback<GpsInfo> callback) {
        Map<String, Object> innerMap = buildInnerBaseMap(vin, null);
        postTokenSecure("/control/getGpsInfo", innerMap, vin, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject triggerResult) {
                String serial = triggerResult.optString("requestSerial");
                Map<String, Object> pollInnerMap = buildInnerBaseMap(vin, serial);
                postTokenSecure("/control/getGpsInfoResult", pollInnerMap, vin, new BydApiCallback<JSONObject>() {
                    @Override
                    public void onSuccess(JSONObject result) {
                        GpsInfo gps = new GpsInfo();
                        JSONObject dataObj = result.optJSONObject("data");
                        if (dataObj != null) {
                            gps.setLatitude(dataObj.optDouble("latitude", 0.0));
                            gps.setLongitude(dataObj.optDouble("longitude", 0.0));
                            gps.setSpeed(dataObj.optDouble("speed", 0.0));
                            gps.setDirection(dataObj.optDouble("direction", 0.0));
                            long gpsTime = dataObj.optLong("gpsTimeStamp", 0);
                            gps.setTimestamp(gpsTime > 0 ? gpsTime * 1000L : System.currentTimeMillis());
                        } else {
                            gps.setLatitude(result.optDouble("latitude", 0.0));
                            gps.setLongitude(result.optDouble("longitude", 0.0));
                            gps.setSpeed(result.optDouble("speed", 0.0));
                            gps.setDirection(result.optDouble("direction", 0.0));
                            gps.setTimestamp(result.optLong("time", System.currentTimeMillis()));
                        }
                        callback.onSuccess(gps);
                    }

                    @Override
                    public void onError(String msg, Exception e) {
                        callback.onError(msg, e);
                    }
                });
            }

            @Override
            public void onError(String msg, Exception e) {
                callback.onError(msg, e);
            }
        });
    }

    public void fetchChargingStatus(String vin, BydApiCallback<ChargingStatus> callback) {
        Map<String, Object> innerMap = buildInnerBaseMap(vin, null);
        postTokenSecure("/control/smartCharge/homePage", innerMap, vin, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject result) {
                ChargingStatus status = new ChargingStatus();
                status.setCharging(result.optInt("chargingState", 0) == 1);
                int connState = result.optInt("connectState", 0);
                status.setConnected(connState >= 1);
                status.setRemainingHours(result.optInt("fullHour", -1));
                status.setRemainingMinutes(result.optInt("fullMinute", -1));
                status.setChargeRate(result.optDouble("rate", 0.0));
                
                int battery = result.optInt("soc", 0);
                if (battery == 0) {
                    battery = result.optInt("elecPercent", 0);
                }
                status.setBatteryPercentage(battery);
                callback.onSuccess(status);
            }

            @Override
            public void onError(String msg, Exception e) {
                callback.onError(msg, e);
            }
        });
    }

    public void fetchEnergyConsumption(String vin, String modelName, BydApiCallback<EnergyConsumption> callback) {
        Map<String, Object> innerMap = buildInnerBaseMap(vin, null);
        innerMap.put("powerType", "0");
        innerMap.put("requestType", 0);
        if (modelName != null && !modelName.isEmpty()) {
            innerMap.put("autoModelNameOut", modelName);
        }
        postTokenSecure("/vehicleInfo/vehicle/getEnergyConsumption", innerMap, vin, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject result) {
                EnergyConsumption energy = new EnergyConsumption();
                
                JSONObject cumul = result.optJSONObject("cumulativeEnergyConsumption");
                if (cumul != null) {
                    energy.setOdometer(cumul.optDouble("totalMileage", 0.0));
                } else {
                    energy.setOdometer(result.optDouble("totalMileage", 0.0));
                }
                
                energy.setInstantPower(result.optDouble("gl", 0.0));
                
                JSONObject nearest = result.optJSONObject("nearestEnergyConsumption");
                if (nearest != null) {
                    energy.setAvgEnergyConsumption(nearest.optString("avgEvConsumption", "--") + " kWh/100km");
                    energy.setRecent50kmEnergy(nearest.optString("evConsumption", "--") + " kWh/100km");
                } else {
                    energy.setAvgEnergyConsumption(result.optString("energyConsumption", "--") + " kWh/100km");
                    energy.setRecent50kmEnergy(result.optString("recent50kmEnergy", "--"));
                }
                
                callback.onSuccess(energy);
            }

            @Override
            public void onError(String msg, Exception e) {
                callback.onError(msg, e);
            }
        });
    }

    private void pollControlResult(String vin, String commandType, String serial, String pin, int attempt, BydApiCallback<Boolean> callback) {
        logDebug("CONTROL_POLL", "Polling attempt " + attempt + " for serial: " + serial);
        
        new Thread(() -> {
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            Map<String, Object> innerMap = buildInnerBaseMap(vin, serial);
            innerMap.put("commandType", commandType);
            innerMap.put("commandPwd", CryptoUtils.md5Hex(pin));

            postTokenSecure("/control/remoteControlResult", innerMap, vin, new BydApiCallback<JSONObject>() {
                @Override
                public void onSuccess(JSONObject result) {
                    logDebug("CONTROL_POLL_RESP", result.toString());
                    int controlState = result.optInt("controlState", 0);
                    int res = result.optInt("res", 0);

                    if (controlState == 1 || res == 2) {
                        logDebug("CONTROL_POLL", "Command succeeded (controlState=" + controlState + ", res=" + res + ")");
                        callback.onSuccess(true);
                    } else if (controlState == 2 || res > 2) {
                        String msg = result.optString("message", result.optString("msg", "실패"));
                        logDebug("CONTROL_POLL", "Command failed (controlState=" + controlState + ", res=" + res + "): " + msg);
                        callback.onError("제어 실패: " + msg, null);
                    } else {
                        if (attempt < 10) {
                            pollControlResult(vin, commandType, serial, pin, attempt + 1, callback);
                        } else {
                            logDebug("CONTROL_POLL", "Polling timeout. Final state was pending.");
                            callback.onError("제어 시간 초과 (대기 상태 지속)", null);
                        }
                    }
                }

                @Override
                public void onError(String msg, Exception e) {
                    logDebug("CONTROL_POLL_ERR", "Polling error: " + msg);
                    if (attempt < 10) {
                        pollControlResult(vin, commandType, serial, pin, attempt + 1, callback);
                    } else {
                        callback.onError("폴링 중 오류: " + msg, e);
                    }
                }
            });
        }).start();
    }

    private void sendRemoteControlCommand(String vin, String commandType, Map<String, Object> controlParams, String pin, BydApiCallback<Boolean> callback) {
        logDebug("CONTROL_SEND", "Sending command: " + commandType + " with params: " + (controlParams != null ? toSortedJson(controlParams) : "null"));
        
        Map<String, Object> innerMap = buildInnerBaseMap(vin, null);
        innerMap.put("commandType", commandType);
        innerMap.put("commandPwd", CryptoUtils.md5Hex(pin));
        if (controlParams != null) {
            innerMap.put("controlParamsMap", toSortedJson(controlParams));
        }

        postTokenSecure("/control/remoteControl", innerMap, vin, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject result) {
                logDebug("CONTROL_RESP", result.toString());
                int controlState = result.optInt("controlState", 0);
                int res = result.optInt("res", 0);
                String serial = result.optString("requestSerial");

                if (controlState == 1 || res == 2) {
                    callback.onSuccess(true);
                } else if (controlState == 2 || res > 2) {
                    String msg = result.optString("message", result.optString("msg", "실패"));
                    callback.onError("제어 실패: " + msg, null);
                } else {
                    if (serial != null && !serial.isEmpty()) {
                        pollControlResult(vin, commandType, serial, pin, 1, callback);
                    } else {
                        logDebug("CONTROL_SEND", "Command is pending but no requestSerial returned.");
                        callback.onSuccess(false);
                    }
                }
            }

            @Override
            public void onError(String msg, Exception e) {
                logDebug("CONTROL_ERR", "Send error: " + msg);
                callback.onError(msg, e);
            }
        });
    }

    public void lock(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "LOCKDOOR", null, pin, callback);
    }

    public void unlock(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "OPENDOOR", null, pin, callback);
    }

    public void startClimate(String vin, double temp, int durationMinutes, String pin, BydApiCallback<Boolean> callback) {
        startClimate(vin, temp, durationMinutes, 2, null, pin, callback); // 기본값: 내기순환(2), Auto wind speed
    }

    public void startClimate(String vin, double temp, int durationMinutes, int cycleMode, String pin, BydApiCallback<Boolean> callback) {
        startClimate(vin, temp, durationMinutes, cycleMode, null, pin, callback); // 기본값: Auto wind speed
    }

    public void startClimate(String vin, double temp, int durationMinutes, int cycleMode, Integer windLevel, String pin, BydApiCallback<Boolean> callback) {
        Map<String, Object> params = new LinkedHashMap<>();
        if ("KR".equalsIgnoreCase(config.getCountryCode())) {
            params.put("airSet", null);
            params.put("remoteMode", 4);
            params.put("timeSpan", minutesToTimeSpan(durationMinutes));
            params.put("mainSettingTemp", celsiusToScaleKR(temp));
            params.put("copilotSettingTemp", celsiusToScaleKR(temp));
            params.put("cycleMode", cycleMode); // 1 = 외기순환, 2 = 내기순환
            params.put("airAccuracy", 2);
            if (windLevel != null) {
                params.put("airConditioningMode", 2); // 2 = MANUAL
                params.put("windLevel", windLevel);
            } else {
                params.put("airConditioningMode", 1); // 1 = AUTO
            }
        } else {
            params.put("mainSettingTemp", celsiusToScale(temp));
            params.put("mainSettingTempNew", temp * 2.0);
            params.put("copilotSettingTemp", celsiusToScale(temp));
            params.put("copilotSettingTempNew", temp * 2.0);
            params.put("cycleMode", cycleMode); // 1 = 외기순환, 2 = 내기순환
            params.put("timeSpan", minutesToTimeSpan(durationMinutes));
            params.put("remoteMode", 4);
            params.put("airAccuracy", 1);
            if (windLevel != null) {
                params.put("airConditioningMode", 2); // 2 = MANUAL
                params.put("windLevel", windLevel);
            } else {
                params.put("airConditioningMode", 1); // 1 = AUTO
            }
            params.put("airSet", null);
        }
        sendRemoteControlCommand(vin, "OPENAIR", params, pin, callback);
    }

    public void stopClimate(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "CLOSEAIR", null, pin, callback);
    }

    public void turnOffEngine(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "TURNOFFENGINE", null, pin, callback);
    }

    public void controlSeatClimate(String vin, SeatClimateParams params, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "VENTILATIONHEATING", params.toMap(), pin, callback);
    }

    public void openWindows(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "OPENWINDOW", null, pin, callback);
    }

    public void closeWindows(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "CLOSEWINDOW", null, pin, callback);
    }

    public void openTrunk(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "OPENTRUNK", null, pin, callback);
    }

    public void closeTrunk(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "CLOSETRUNK", null, pin, callback);
    }

    public void findCar(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "FINDCAR", null, pin, callback);
    }

    public void flashLights(String vin, String pin, BydApiCallback<Boolean> callback) {
        sendRemoteControlCommand(vin, "FLASHLIGHTNOWHISTLE", null, pin, callback);
    }

    public void heatBattery(String vin, boolean on, String pin, BydApiCallback<Boolean> callback) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("batteryHeatSwitch", on ? 1 : 0);
        sendRemoteControlCommand(vin, "BATTERYHEAT", params, pin, callback);
    }

    public void toggleSmartCharging(String vin, boolean enable, BydApiCallback<Boolean> callback) {
        Map<String, Object> innerMap = buildInnerBaseMap(vin, null);
        innerMap.put("smartChargeSwitch", enable ? "1" : "0");
        postTokenSecure("/control/smartCharge/changeChargeStatue", innerMap, vin, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject result) {
                callback.onSuccess(result.optInt("res") == 2 || "SUCCESS".equalsIgnoreCase(result.optString("message")));
            }

            @Override
            public void onError(String msg, Exception e) {
                callback.onError(msg, e);
            }
        });
    }

    public void startCharging(String vin, boolean start, BydApiCallback<Boolean> callback) {
        Map<String, Object> innerMap = buildInnerBaseMap(vin, null);
        innerMap.put("timeZone", "");
        innerMap.put("status", start ? "1" : "0");
        postTokenSecure("/control/smartCharge/changeChargeStatue", innerMap, vin, new BydApiCallback<JSONObject>() {
            @Override
            public void onSuccess(JSONObject result) {
                callback.onSuccess(result.optInt("res") == 2 || "SUCCESS".equalsIgnoreCase(result.optString("message")));
            }

            @Override
            public void onError(String msg, Exception e) {
                callback.onError(msg, e);
            }
        });
    }

    private int celsiusToScale(double tempC) {
        if (tempC < 15.0 || tempC > 31.0) {
            throw new IllegalArgumentException("Temperature must be between 15.0 and 31.0 ℃");
        }
        return Math.max(1, Math.min(17, (int) Math.round(tempC - 14.0)));
    }

    private int celsiusToScaleKR(double tempC) {
        // 한국 BYD 앱 규격: 섭씨 = 16.5 + (코드 / 2.0) => 코드 = (섭씨 - 16.5) * 2.0 (범위 1 = 17°C ~ 21 = 27°C)
        int scale = (int) Math.round((tempC - 16.5) * 2.0);
        return Math.max(1, Math.min(21, scale));
    }

    private double scaleToCelsiusKR(int scale) {
        return 16.5 + (scale / 2.0);
    }

    private int minutesToTimeSpan(int minutes) {
        switch (minutes) {
            case 10: return 1;
            case 15: return 2;
            case 20: return 3;
            case 25: return 4;
            case 30: return 5;
            default:
                throw new IllegalArgumentException("Climate duration must be 10, 15, 20, 25, or 30 minutes");
        }
    }
}

