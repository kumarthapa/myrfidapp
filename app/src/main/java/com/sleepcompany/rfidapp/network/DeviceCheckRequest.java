package com.sleepcompany.rfidapp.network;

import com.google.gson.annotations.SerializedName;

public class DeviceCheckRequest {

    @SerializedName("device_id")
    private String deviceId;

    @SerializedName("current_version_code")
    private Integer currentVersionCode;

    public DeviceCheckRequest(String deviceId, Integer currentVersionCode) {
        this.deviceId = deviceId;
        this.currentVersionCode = currentVersionCode;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public Integer getCurrentVersionCode() {
        return currentVersionCode;
    }
}
