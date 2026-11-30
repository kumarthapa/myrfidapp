package com.sleepcompany.rfidapp.model;

import com.google.gson.annotations.SerializedName;

public class UpdateProductDetailsRequest {

    @SerializedName("tag_id")
    private String tagId;

    @SerializedName("product_name")
    private String productName;

    @SerializedName("sku")
    private String sku;

    @SerializedName("size")
    private String size;

    /*
     * Keep the same JSON field naming used by the existing product/reprocess flow.
     */
    @SerializedName("lastCode")
    private String lastCode;

    @SerializedName("actual_foam_size")
    private String actualFoamSize;

    /*
     * Product / QA edit description.
     * This is NOT QC stage remarks.
     */
    @SerializedName("qa_edit_description")
    private String qaEditDescription;

    /*
     * Existing 4-argument constructor.
     * Keep this for compatibility with older/simple callers.
     */
    public UpdateProductDetailsRequest(
            String tagId,
            String productName,
            String sku,
            String actualFoamSize
    ) {
        this.tagId = tagId;
        this.productName = productName;
        this.sku = sku;
        this.size = null;
        this.lastCode = null;
        this.actualFoamSize = actualFoamSize;
        this.qaEditDescription = null;
    }

    /*
     * Existing full constructor retained for compatibility.
     * Callers using the old Product Name + SKU + Size flow will send no Last Code.
     */
    public UpdateProductDetailsRequest(
            String tagId,
            String productName,
            String sku,
            String size,
            String actualFoamSize,
            String qaEditDescription
    ) {
        this(
                tagId,
                productName,
                sku,
                size,
                null,
                actualFoamSize,
                qaEditDescription
        );
    }

    /*
     * ScannerActivity constructor:
     * Product Name + SKU + Size + Last Code + optional QA edit description.
     */
    public UpdateProductDetailsRequest(
            String tagId,
            String productName,
            String sku,
            String size,
            String lastCode,
            String actualFoamSize,
            String qaEditDescription
    ) {
        this.tagId = tagId;
        this.productName = productName;
        this.sku = sku;
        this.size = size;
        this.lastCode = lastCode;
        this.actualFoamSize = actualFoamSize;
        this.qaEditDescription = qaEditDescription;
    }

    public String getTagId() {
        return tagId;
    }

    public String getProductName() {
        return productName;
    }

    public String getSku() {
        return sku;
    }

    public String getSize() {
        return size;
    }

    public String getLastCode() {
        return lastCode;
    }

    public String getActualFoamSize() {
        return actualFoamSize;
    }

    public String getQaEditDescription() {
        return qaEditDescription;
    }

    public void setTagId(String tagId) {
        this.tagId = tagId;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public void setSize(String size) {
        this.size = size;
    }

    public void setLastCode(String lastCode) {
        this.lastCode = lastCode;
    }

    public void setActualFoamSize(String actualFoamSize) {
        this.actualFoamSize = actualFoamSize;
    }

    public void setQaEditDescription(String qaEditDescription) {
        this.qaEditDescription = qaEditDescription;
    }
}