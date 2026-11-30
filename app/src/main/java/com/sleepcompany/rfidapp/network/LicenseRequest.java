package com.sleepcompany.rfidapp.network;

import com.google.gson.annotations.SerializedName;

public class LicenseRequest {

    @SerializedName("device_id")
    private String deviceId;

    @SerializedName("license_key")
    private String licenseKey;

    @SerializedName("current_version_code")
    private Integer currentVersionCode;

    public LicenseRequest(String deviceId, String licenseKey, Integer currentVersionCode) {
        this.deviceId = deviceId;
        this.licenseKey = licenseKey;
        this.currentVersionCode = currentVersionCode;
    }

    // getters (optional)
    public String getDeviceId() {
        return deviceId;
    }

    public String getLicenseKey() {
        return licenseKey;
    }

    public Integer getCurrentVersionCode() {
        return currentVersionCode;
    }
}
