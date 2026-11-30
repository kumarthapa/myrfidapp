package com.sleepcompany.rfidapp.network;

import com.google.gson.annotations.SerializedName;

public class CreateLicenseRequest {

    @SerializedName("device_id")
    private String deviceId;

    @SerializedName("end_date")
    private String endDate;

    @SerializedName("status")
    private String status;

    @SerializedName("current_version_code")
    private Integer currentVersionCode;

    public CreateLicenseRequest(String deviceId,
                                String endDate,
                                String status,
                                Integer currentVersionCode) {
        this.deviceId = deviceId;
        this.endDate = endDate;
        this.status = status;
        this.currentVersionCode = currentVersionCode;
    }

    // Getters (optional, Gson does not require them)
    public String getDeviceId() {
        return deviceId;
    }

    public String getEndDate() {
        return endDate;
    }

    public String getStatus() {
        return status;
    }

    public Integer getCurrentVersionCode() {
        return currentVersionCode;
    }
}
