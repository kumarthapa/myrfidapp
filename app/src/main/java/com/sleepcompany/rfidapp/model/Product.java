package com.sleepcompany.rfidapp.model;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Represents a Product as returned by the backend API.
 *
 * Includes:
 * - Product identity/details
 * - Latest process history
 * - Latest defect points
 * - Reprocess state
 */
public class Product {

    @SerializedName("tag_id")
    private String tagId;

    @SerializedName("id")
    private String id;

    @SerializedName("product_name")
    private String product_name;

    @SerializedName("sku")
    private String sku;

    @SerializedName("reference_code")
    private String reference_code;

    // Actual foam size received from backend
    @SerializedName("actual_foam_size")
    private String actualFoamSize;

    @SerializedName("size")
    private String size;

    @SerializedName("qa_code")
    private String qa_code;

    @SerializedName("lastCode")
    private String lastCode;

    @SerializedName("quantity")
    private int quantity;

    @SerializedName("status")
    private String status;

    // --------------------------------------------------
    // LATEST PROCESS INFO
    // --------------------------------------------------

    @SerializedName("stage")
    private String stage;

    @SerializedName("latest_stage")
    private String latest_stage;

    @SerializedName("latest_status")
    private String latest_status;

    @SerializedName("latest_remarks")
    private String latest_remarks;

    @SerializedName("latest_defects_points")
    private List<String> latestDefectsPoints;

    @SerializedName("is_reprocess")
    private boolean isReprocess;

    @SerializedName("created_at")
    private String created_at;

    // --------------------------------------------------
    // REQUIRED NO-ARG CONSTRUCTOR
    // --------------------------------------------------

    /**
     * Required by Gson/Retrofit and manual object mapping.
     */
    public Product() {
    }

    // --------------------------------------------------
    // FULL CONSTRUCTOR
    // --------------------------------------------------

    /**
     * Existing constructor signature is retained for compatibility with code
     * that manually creates Product objects.
     *
     * actualFoamSize is intentionally not added to this existing constructor
     * so current constructor usages do not break.
     */
    public Product(
            String id,
            String product_name,
            String sku,
            String size,
            int quantity,
            String latest_stage,
            String stage,
            String latest_status,
            String qa_code,
            String lastCode,
            String latest_remarks,
            String reference_code,
            List<String> latestDefectsPoints,
            String tagId,
            String created_at
    ) {
        this.id = id;
        this.product_name = product_name;
        this.sku = sku;
        this.reference_code = reference_code;
        this.size = size;
        this.qa_code = qa_code;
        this.lastCode = lastCode;
        this.quantity = quantity;
        this.latest_stage = latest_stage;
        this.stage = stage;
        this.latest_status = latest_status;
        this.latest_remarks = latest_remarks;
        this.latestDefectsPoints = latestDefectsPoints;
        this.tagId = tagId;
        this.created_at = created_at;
    }

    // --------------------------------------------------
    // GETTERS
    // --------------------------------------------------

    public String getId() {
        return id;
    }

    public String getProductName() {
        return product_name;
    }

    public String getSku() {
        return sku;
    }

    public String getReferenceCode() {
        return reference_code;
    }

    public String getActualFoamSize() {
        return actualFoamSize;
    }

    public String getSize() {
        return size;
    }

    public String getQAcode() {
        return qa_code;
    }

    public String getLastCode() {
        return lastCode;
    }

    public int getQuantity() {
        return quantity;
    }

    public String getQcStatus() {
        return status;
    }

    public String getLatestStage() {
        return latest_stage;
    }

    public String getStage() {
        return stage;
    }

    public String getLatestStatus() {
        return latest_status;
    }

    public String getLatestRemarks() {
        return latest_remarks;
    }

    public List<String> getLatestDefectsPoints() {
        return latestDefectsPoints;
    }

    public boolean isReprocess() {
        return isReprocess;
    }

    public String getTagId() {
        return tagId;
    }

    public String getCreatedAt() {
        return created_at;
    }

    // --------------------------------------------------
    // SETTERS
    // --------------------------------------------------

    public void setId(String id) {
        this.id = id;
    }

    public void setProductName(String product_name) {
        this.product_name = product_name;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public void setQAcode(String qa_code) {
        this.qa_code = qa_code;
    }

    public void setLastCode(String lastCode) {
        this.lastCode = lastCode;
    }

    public void setReferenceCode(String reference_code) {
        this.reference_code = reference_code;
    }

    public void setActualFoamSize(String actualFoamSize) {
        this.actualFoamSize = actualFoamSize;
    }

    public void setSize(String size) {
        this.size = size;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public void setQcStatus(String status) {
        this.status = status;
    }

    public void setLatestStage(String latest_stage) {
        this.latest_stage = latest_stage;
    }

    public void setLatestStatus(String latest_status) {
        this.latest_status = latest_status;
    }

    public void setLatestRemarks(String latest_remarks) {
        this.latest_remarks = latest_remarks;
    }

    public void setLatestDefectsPoints(List<String> latestDefectsPoints) {
        this.latestDefectsPoints = latestDefectsPoints;
    }

    public void setReprocess(boolean reprocess) {
        isReprocess = reprocess;
    }

    public void setTagId(String tagId) {
        this.tagId = tagId;
    }

    public void setCreatedAt(String created_at) {
        this.created_at = created_at;
    }
}