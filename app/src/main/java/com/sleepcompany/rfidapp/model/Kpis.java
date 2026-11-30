package com.sleepcompany.rfidapp.model;

import com.google.gson.annotations.SerializedName;

/**
 * Today's production stage counts returned by Dashboard API.
 */
public class Kpis {

    @SerializedName("bonding_today")
    public Integer bonding_today;

    @SerializedName("tape_edge_today")
    public Integer tape_edge_today;

    @SerializedName("zip_cover_today")
    public Integer zip_cover_today;

    @SerializedName("packaging_today")
    public Integer packaging_today;
}