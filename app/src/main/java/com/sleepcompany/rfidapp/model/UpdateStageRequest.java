package com.sleepcompany.rfidapp.model;

import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.List;

/**
 * Request model for updating a product stage.
 */
public class UpdateStageRequest {

    @SerializedName("tag_id")
    private String tagId;

    @SerializedName("stage")
    private String stage;

    @SerializedName("status")
    private String status;

    @SerializedName("defects_points")
    private List<String> defectsPoints;

    @SerializedName("remarks")
    private String remarks;

    // Optional actual foam size
    @SerializedName("actual_foam_size")
    private String actualFoamSize;

    /**
     * Existing constructor retained for compatibility.
     */
    public UpdateStageRequest(
            String tagId,
            String stage,
            String status,
            List<String> defectsPoints,
            String remarks
    ) {
        this(
                tagId,
                stage,
                status,
                defectsPoints,
                remarks,
                null
        );
    }

    /**
     * New constructor with actual foam size.
     */
    public UpdateStageRequest(
            String tagId,
            String stage,
            String status,
            List<String> defectsPoints,
            String remarks,
            String actualFoamSize
    ) {
        this.tagId = tagId;
        this.stage = stage;
        this.status = status;

        // Ensure we never send null defects array.
        this.defectsPoints =
                defectsPoints != null
                        ? defectsPoints
                        : new ArrayList<>();

        this.remarks = remarks;
        this.actualFoamSize = actualFoamSize;
    }

    // --------------------------------------------------
    // GETTERS
    // --------------------------------------------------

    public String getTagId() {
        return tagId;
    }

    public String getStage() {
        return stage;
    }

    public String getStatus() {
        return status;
    }

    public List<String> getDefectsPoints() {
        return defectsPoints;
    }

    public String getRemarks() {
        return remarks;
    }

    public String getActualFoamSize() {
        return actualFoamSize;
    }

    // --------------------------------------------------
    // SETTERS
    // --------------------------------------------------

    public void setTagId(String tagId) {
        this.tagId = tagId;
    }

    public void setStage(String stage) {
        this.stage = stage;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public void setDefectsPoints(List<String> defectsPoints) {
        this.defectsPoints =
                defectsPoints != null
                        ? defectsPoints
                        : new ArrayList<>();
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }

    public void setActualFoamSize(String actualFoamSize) {
        this.actualFoamSize = actualFoamSize;
    }
}