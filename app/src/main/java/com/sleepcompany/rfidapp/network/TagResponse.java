package com.sleepcompany.rfidapp.network;

import com.google.gson.annotations.SerializedName;
import com.sleepcompany.rfidapp.model.BondingProductModel;
import com.sleepcompany.rfidapp.model.Product;

/**
 * API response for fetching/updating product by tag ID.
 *
 * JSON may include:
 * {
 *   "success": true,
 *   "message": "...",
 *   "qa_code_updated": true,
 *   "remark": "...",
 *   "product": { ... }
 * }
 */
public class TagResponse {

    private boolean success;
    private String message;

    /**
     * Returned by updateProductDetails().
     * True only when the backend actually regenerated/changed QA Code.
     */
    @SerializedName("qa_code_updated")
    private boolean qaCodeUpdated;

    /**
     * Optional remark returned by updateProductDetails().
     */
    @SerializedName("remark")
    private String remark;

    /**
     * Main JSON-mapped product.
     *
     * Used directly by Reprocess flow.
     */
    @SerializedName("product")
    private BondingProductModel bondingProductModel;

    /**
     * Converted Product object used by ScannerActivity
     * and other legacy Product-based flows.
     *
     * Not mapped directly by Gson.
     */
    private transient Product legacyProduct;

    // =========================
    // BASIC
    // =========================

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }

    public boolean isQaCodeUpdated() {
        return qaCodeUpdated;
    }

    public String getRemark() {
        return remark;
    }

    // =========================
    // REPROCESS FLOW
    // =========================

    public BondingProductModel getReprocessProduct() {
        return bondingProductModel;
    }

    // =========================
    // SCANNER / PRODUCT FLOW
    // =========================

    public Product getProduct() {

        if (legacyProduct != null) {
            return legacyProduct;
        }

        if (bondingProductModel == null) {
            return null;
        }

        legacyProduct = new Product(
                bondingProductModel.getId(),
                bondingProductModel.getProductName(),
                bondingProductModel.getSku(),
                bondingProductModel.getSize(),
                bondingProductModel.getQuantity(),
                bondingProductModel.getLatestStage(),
                bondingProductModel.getLatestStage(),
                bondingProductModel.getLatestStatus(),
                bondingProductModel.getQAcode(),
                bondingProductModel.getLastCode(),
                bondingProductModel.getLatestRemarks(),
                bondingProductModel.getReferenceCode(),
                bondingProductModel.getLatestDefectsPoints(),
                bondingProductModel.getTagId(),
                bondingProductModel.getCreatedAt()
        );

        /*
         * actual_foam_size is not part of the existing Product constructor.
         * Set it separately so ScannerActivity receives the value returned
         * from the backend.
         */
        legacyProduct.setActualFoamSize(
                bondingProductModel.getActualFoamSize()
        );

        return legacyProduct;
    }
}