package com.sleepcompany.rfidapp.model;
import com.google.gson.annotations.SerializedName;

public class DashboardResponse {

    @SerializedName("success")
    public Boolean success;

    @SerializedName("message")
    public String message;

    @SerializedName("data")
    public Data data;

    public static class Data {

        @SerializedName("kpis")
        public Kpis kpis;

        @SerializedName("date")
        public String date;
    }
}
