package com.sleepcompany.rfidapp.network;

import com.google.gson.annotations.SerializedName;

public class UpdateCheckResponse {

    @SerializedName("update_required")
    private boolean updateRequired;

    @SerializedName("latest_version_code")
    private int latestVersionCode;

    @SerializedName("apk_url")
    private String apkUrl;

    @SerializedName("message")
    private String message;

    public boolean isUpdateRequired() {
        return updateRequired;
    }

    public int getLatestVersionCode() {
        return latestVersionCode;
    }

    public String getApkUrl() {
        return apkUrl;
    }

    public String getMessage() {
        return message;
    }
}
