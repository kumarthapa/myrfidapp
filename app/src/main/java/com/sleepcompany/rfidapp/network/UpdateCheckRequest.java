package com.sleepcompany.rfidapp.network;

import com.google.gson.annotations.SerializedName;

public class UpdateCheckRequest {

    @SerializedName("device_id")
    private String deviceId;

    @SerializedName("current_version_code")
    private int currentVersionCode;

    public UpdateCheckRequest(String deviceId, int currentVersionCode) {
        this.deviceId = deviceId;
        this.currentVersionCode = currentVersionCode;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public int getCurrentVersionCode() {
        return currentVersionCode;
    }
}
