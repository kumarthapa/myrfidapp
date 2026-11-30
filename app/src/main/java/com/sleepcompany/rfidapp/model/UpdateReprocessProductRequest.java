package com.sleepcompany.rfidapp.model;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * UpdateReprocessProductRequest
 *
 * Request model used only for the dedicated Reprocess flow.
 *
 * Important workflow rules:
 * - tag_id identifies the physical mattress being reprocessed.
 * - RFID remains unchanged during Reprocess.
 * - actual_foam_size is intentionally NOT part of this request.
 *   It is read-only during Reprocess and the backend preserves the
 *   existing products.actual_foam_size value.
 * - Stage/status are NOT sent from Android.
 *   Backend always creates:
 *
 *      stage  = reprocess
 *      status = RETURN
 *
 * - destination_location_id represents the plant where the mattress
 *   will continue its new Reprocess cycle.
 *
 * - If destination_location_id is different from the mattress's current
 *   products.location_id, the backend transfers the mattress to the
 *   selected destination plant.
 *
 * - If destination_location_id is the same as the current plant,
 *   normal same-plant Reprocess occurs.
 */
public class UpdateReprocessProductRequest {

    // =========================================================
    // REQUIRED MATTRESS IDENTITY
    // =========================================================

    @SerializedName("tag_id")
    private String tagId;


    // =========================================================
    // REPROCESS PRODUCT FIELDS
    // =========================================================

    @SerializedName("product_name")
    private String productName;

    @SerializedName("sku")
    private String sku;

    /**
     * Base/model QA value selected from Bonding Plan.
     *
     * Backend combines:
     *
     * qa_code + lastCode
     *
     * to create the final QA Code.
     */
    @SerializedName("qa_code")
    private String qaCode;

    @SerializedName("lastCode")
    private String lastCode;

    @SerializedName("size")
    private String size;

    @SerializedName("model")
    private String model;

    @SerializedName("bonding_plan_product_id")
    private Long bondingPlanProductId;


    // =========================================================
    // DESTINATION PLANT
    // =========================================================

    /**
     * Plant where this Reprocess cycle will continue.
     *
     * Example:
     *
     * Current mattress plant = Plant A
     * destinationLocationId = Plant B
     *
     * Backend will:
     *
     * products.location_id
     * Plant A -> Plant B
     *
     * and create:
     *
     * Reprocess / RETURN
     * location_id = Plant B
     *
     * For same-plant Reprocess:
     *
     * current plant = Plant A
     * destinationLocationId = Plant A
     *
     * No location transfer occurs.
     */
    @SerializedName("destination_location_id")
    private Long destinationLocationId;


    // =========================================================
    // QC DETAILS
    // =========================================================

    @SerializedName("defects_points")
    private List<String> defectsPoints;

    @SerializedName("remarks")
    private String remarks;


    // =========================================================
    // CONSTRUCTORS
    // =========================================================

    /**
     * Full Reprocess request constructor.
     */
    public UpdateReprocessProductRequest(
            String tagId,
            String productName,
            String sku,
            String qaCode,
            String lastCode,
            String size,
            String model,
            Long bondingPlanProductId,
            Long destinationLocationId,
            List<String> defectsPoints,
            String remarks
    ) {
        this.tagId = tagId;
        this.productName = productName;
        this.sku = sku;
        this.qaCode = qaCode;
        this.lastCode = lastCode;
        this.size = size;
        this.model = model;
        this.bondingPlanProductId = bondingPlanProductId;
        this.destinationLocationId = destinationLocationId;
        this.defectsPoints = defectsPoints;
        this.remarks = remarks;
    }


    /**
     * Reprocess request without defects and remarks.
     */
    public UpdateReprocessProductRequest(
            String tagId,
            String productName,
            String sku,
            String qaCode,
            String lastCode,
            String size,
            String model,
            Long bondingPlanProductId,
            Long destinationLocationId
    ) {
        this(
                tagId,
                productName,
                sku,
                qaCode,
                lastCode,
                size,
                model,
                bondingPlanProductId,
                destinationLocationId,
                null,
                null
        );
    }


    // =========================================================
    // GETTERS
    // =========================================================

    public String getTagId() {
        return tagId;
    }

    public String getProductName() {
        return productName;
    }

    public String getSku() {
        return sku;
    }

    public String getQaCode() {
        return qaCode;
    }

    public String getLastCode() {
        return lastCode;
    }

    public String getSize() {
        return size;
    }

    public String getModel() {
        return model;
    }

    public Long getBondingPlanProductId() {
        return bondingPlanProductId;
    }

    public Long getDestinationLocationId() {
        return destinationLocationId;
    }

    public List<String> getDefectsPoints() {
        return defectsPoints;
    }

    public String getRemarks() {
        return remarks;
    }


    // =========================================================
    // SETTERS
    // =========================================================

    public void setTagId(String tagId) {
        this.tagId = tagId;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public void setQaCode(String qaCode) {
        this.qaCode = qaCode;
    }

    public void setLastCode(String lastCode) {
        this.lastCode = lastCode;
    }

    public void setSize(String size) {
        this.size = size;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public void setBondingPlanProductId(Long bondingPlanProductId) {
        this.bondingPlanProductId = bondingPlanProductId;
    }

    public void setDestinationLocationId(Long destinationLocationId) {
        this.destinationLocationId = destinationLocationId;
    }

    public void setDefectsPoints(List<String> defectsPoints) {
        this.defectsPoints = defectsPoints;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }
}