
package com.sleepcompany.rfidapp.network;
import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Response used only for the dedicated Reprocess RFID lookup API.
 *
 * Endpoint:
 * GET products/reprocess/get-product-details-by-tag-id
 *
 * This class is intentionally separate from TagResponse and
 * BondingProductModel because those classes are shared by other
 * activities in the application.
 */
public class ReprocessProductResponse {

    // =========================================================
    // BASIC RESPONSE
    // =========================================================

    @SerializedName("success")
    private boolean success;

    @SerializedName("message")
    private String message;

    @SerializedName("product")
    private ReprocessProduct product;


    // =========================================================
    // GETTERS
    // =========================================================

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }

    public ReprocessProduct getProduct() {
        return product;
    }


    // =========================================================
    // SETTERS
    // =========================================================

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public void setProduct(ReprocessProduct product) {
        this.product = product;
    }


    // =========================================================
    // REPROCESS PRODUCT
    // =========================================================

    /**
     * Mattress data returned specifically for Reprocess.
     *
     * Includes:
     * - current product/QC data
     * - source plant
     * - logged-in user's default destination plant
     * - Reprocess eligibility
     */
    public static class ReprocessProduct {

        // -------------------------
        // BASIC PRODUCT
        // -------------------------

        @SerializedName("id")
        private Long id;

        @SerializedName("product_name")
        private String productName;

        @SerializedName("sku")
        private String sku;

        @SerializedName("actual_foam_size")
        private String actualFoamSize;

        @SerializedName("size")
        private String size;

        @SerializedName("quantity")
        private Integer quantity;


        // -------------------------
        // CURRENT QC STATE
        // -------------------------

        @SerializedName("latest_stage")
        private String latestStage;

        @SerializedName("latest_status")
        private String latestStatus;

        @SerializedName("latest_remarks")
        private String latestRemarks;

        @SerializedName("latest_defects_points")
        private List<String> latestDefectsPoints;


        // -------------------------
        // TIMESTAMPS
        // -------------------------

        @SerializedName("created_at")
        private String createdAt;

        @SerializedName("updated_at")
        private String updatedAt;


        // -------------------------
        // RFID / QA
        // -------------------------

        @SerializedName("tag_id")
        private String tagId;

        @SerializedName("qa_code")
        private String qaCode;

        @SerializedName("ref_qa_code")
        private String refQaCode;

        @SerializedName("lastCode")
        private String lastCode;

        @SerializedName("reference_code")
        private String referenceCode;


        // -------------------------
        // CURRENT / SOURCE PLANT
        // -------------------------

        @SerializedName("location_id")
        private Long locationId;

        @SerializedName("source_location_id")
        private Long sourceLocationId;

        @SerializedName("source_location_name")
        private String sourceLocationName;

        @SerializedName("source_location_code")
        private String sourceLocationCode;


        // -------------------------
        // DEFAULT DESTINATION PLANT
        // -------------------------

        /**
         * Default destination is the logged-in user's mapped plant.
         * User may later choose another plant from the Reprocess
         * location dropdown.
         */
        @SerializedName("default_destination_location_id")
        private Long defaultDestinationLocationId;

        @SerializedName("default_destination_location_name")
        private String defaultDestinationLocationName;

        @SerializedName("default_destination_location_code")
        private String defaultDestinationLocationCode;


        // -------------------------
        // REPROCESS
        // -------------------------

        @SerializedName("bonding_plan_product_id")
        private Long bondingPlanProductId;

        @SerializedName("is_reprocess")
        private boolean reprocess;

        @SerializedName("eligible_for_reprocess")
        private boolean eligibleForReprocess;


        // =====================================================
        // GETTERS
        // =====================================================

        public Long getId() {
            return id;
        }

        public String getProductName() {
            return productName;
        }

        public String getSku() {
            return sku;
        }

        public String getActualFoamSize() {
            return actualFoamSize;
        }

        public String getSize() {
            return size;
        }

        public Integer getQuantity() {
            return quantity;
        }

        public String getLatestStage() {
            return latestStage;
        }

        public String getLatestStatus() {
            return latestStatus;
        }

        public String getLatestRemarks() {
            return latestRemarks;
        }

        public List<String> getLatestDefectsPoints() {
            return latestDefectsPoints;
        }

        public String getCreatedAt() {
            return createdAt;
        }

        public String getUpdatedAt() {
            return updatedAt;
        }

        public String getTagId() {
            return tagId;
        }

        public String getQaCode() {
            return qaCode;
        }

        /**
         * Compatibility helper matching the old BondingProductModel
         * naming used by ReprocessActivity.
         */
        public String getQAcode() {
            return qaCode;
        }

        public String getRefQaCode() {
            return refQaCode;
        }

        public String getLastCode() {
            return lastCode;
        }

        public String getReferenceCode() {
            return referenceCode;
        }

        public Long getLocationId() {
            return locationId;
        }

        public Long getSourceLocationId() {
            return sourceLocationId;
        }

        public String getSourceLocationName() {
            return sourceLocationName;
        }

        public String getSourceLocationCode() {
            return sourceLocationCode;
        }

        public Long getDefaultDestinationLocationId() {
            return defaultDestinationLocationId;
        }

        public String getDefaultDestinationLocationName() {
            return defaultDestinationLocationName;
        }

        public String getDefaultDestinationLocationCode() {
            return defaultDestinationLocationCode;
        }

        public Long getBondingPlanProductId() {
            return bondingPlanProductId;
        }

        public boolean isReprocess() {
            return reprocess;
        }

        public boolean isEligibleForReprocess() {
            return eligibleForReprocess;
        }


        // =====================================================
        // SETTERS
        // =====================================================

        public void setId(Long id) {
            this.id = id;
        }

        public void setProductName(String productName) {
            this.productName = productName;
        }

        public void setSku(String sku) {
            this.sku = sku;
        }

        public void setActualFoamSize(String actualFoamSize) {
            this.actualFoamSize = actualFoamSize;
        }

        public void setSize(String size) {
            this.size = size;
        }

        public void setQuantity(Integer quantity) {
            this.quantity = quantity;
        }

        public void setLatestStage(String latestStage) {
            this.latestStage = latestStage;
        }

        public void setLatestStatus(String latestStatus) {
            this.latestStatus = latestStatus;
        }

        public void setLatestRemarks(String latestRemarks) {
            this.latestRemarks = latestRemarks;
        }

        public void setLatestDefectsPoints(List<String> latestDefectsPoints) {
            this.latestDefectsPoints = latestDefectsPoints;
        }

        public void setCreatedAt(String createdAt) {
            this.createdAt = createdAt;
        }

        public void setUpdatedAt(String updatedAt) {
            this.updatedAt = updatedAt;
        }

        public void setTagId(String tagId) {
            this.tagId = tagId;
        }

        public void setQaCode(String qaCode) {
            this.qaCode = qaCode;
        }

        public void setRefQaCode(String refQaCode) {
            this.refQaCode = refQaCode;
        }

        public void setLastCode(String lastCode) {
            this.lastCode = lastCode;
        }

        public void setReferenceCode(String referenceCode) {
            this.referenceCode = referenceCode;
        }

        public void setLocationId(Long locationId) {
            this.locationId = locationId;
        }

        public void setSourceLocationId(Long sourceLocationId) {
            this.sourceLocationId = sourceLocationId;
        }

        public void setSourceLocationName(String sourceLocationName) {
            this.sourceLocationName = sourceLocationName;
        }

        public void setSourceLocationCode(String sourceLocationCode) {
            this.sourceLocationCode = sourceLocationCode;
        }

        public void setDefaultDestinationLocationId(Long defaultDestinationLocationId) {
            this.defaultDestinationLocationId = defaultDestinationLocationId;
        }

        public void setDefaultDestinationLocationName(String defaultDestinationLocationName) {
            this.defaultDestinationLocationName = defaultDestinationLocationName;
        }

        public void setDefaultDestinationLocationCode(String defaultDestinationLocationCode) {
            this.defaultDestinationLocationCode = defaultDestinationLocationCode;
        }

        public void setBondingPlanProductId(Long bondingPlanProductId) {
            this.bondingPlanProductId = bondingPlanProductId;
        }

        public void setReprocess(boolean reprocess) {
            this.reprocess = reprocess;
        }

        public void setEligibleForReprocess(boolean eligibleForReprocess) {
            this.eligibleForReprocess = eligibleForReprocess;
        }
    }
}