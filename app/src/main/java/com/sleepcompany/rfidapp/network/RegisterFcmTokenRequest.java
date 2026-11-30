package com.sleepcompany.rfidapp.network;

public class RegisterFcmTokenRequest {

    private String device_id;
    private String fcm_token;
    private int current_version_code;
    private String device_name;
    private String device_model;
    private String android_version;

    public RegisterFcmTokenRequest(
            String device_id,
            String fcm_token,
            int current_version_code,
            String device_name,
            String device_model,
            String android_version
    ) {
        this.device_id = device_id;
        this.fcm_token = fcm_token;
        this.current_version_code = current_version_code;
        this.device_name = device_name;
        this.device_model = device_model;
        this.android_version = android_version;
    }

    public String getDevice_id() {
        return device_id;
    }

    public String getFcm_token() {
        return fcm_token;
    }

    public int getCurrent_version_code() {
        return current_version_code;
    }

    public String getDevice_name() {
        return device_name;
    }

    public String getDevice_model() {
        return device_model;
    }

    public String getAndroid_version() {
        return android_version;
    }
}