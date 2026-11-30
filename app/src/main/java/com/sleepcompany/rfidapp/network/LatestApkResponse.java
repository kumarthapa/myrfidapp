package com.sleepcompany.rfidapp.network;

import com.google.gson.annotations.SerializedName;

public class LatestApkResponse {

    private boolean success;

    @SerializedName("update_required")
    private boolean updateRequired;

    @SerializedName("current_version_code")
    private int currentVersionCode;

    @SerializedName("latest_version_code")
    private int latestVersionCode;

    @SerializedName("apk_url")
    private String apkUrl;

    private String message;

    public boolean isSuccess() {
        return success;
    }

    public boolean isUpdateRequired() {
        return updateRequired;
    }

    public int getCurrentVersionCode() {
        return currentVersionCode;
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