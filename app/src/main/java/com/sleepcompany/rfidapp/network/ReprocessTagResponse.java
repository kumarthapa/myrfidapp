package com.sleepcompany.rfidapp.network;

import com.google.gson.annotations.SerializedName;
import com.sleepcompany.rfidapp.model.BondingProductModel;

/**
 * Response returned after the final Reprocess update.
 *
 * Backend flow:
 *
 * Packaging / PASS
 *      ->
 * Reprocess / RETURN
 *
 * The backend may also transfer the same physical mattress from its
 * current/source plant to a selected destination plant.
 *
 * Important:
 * - The existing BondingProductModel is intentionally reused here.
 * - This class does NOT modify BondingProductModel.
 * - Reprocess-specific lookup models will be handled separately.
 */
public class ReprocessTagResponse {

    // =========================================================
    // BASIC RESPONSE
    // =========================================================

    @SerializedName("success")
    private boolean success;

    @SerializedName("message")
    private String message;


    // =========================================================
    // TRANSFER RESULT
    // =========================================================

    /**
     * true:
     * Mattress moved from one plant to another.
     *
     * false:
     * Mattress was reprocessed in the same plant.
     */
    @SerializedName("location_transferred")
    private boolean locationTransferred;


    /**
     * Plant where the mattress was located before the Reprocess
     * transaction started.
     */
    @SerializedName("source_location")
    private LocationInfo sourceLocation;


    /**
     * Plant where the mattress will continue its new Reprocess cycle.
     */
    @SerializedName("destination_location")
    private LocationInfo destinationLocation;


    // =========================================================
    // UPDATED PRODUCT
    // =========================================================

    /**
     * Updated mattress returned by the backend.
     *
     * Existing BondingProductModel is kept here so current
     * ReprocessActivity update-success handling continues to work.
     */
    @SerializedName("product")
    private BondingProductModel product;


    // =========================================================
    // GETTERS
    // =========================================================

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }

    public boolean isLocationTransferred() {
        return locationTransferred;
    }

    public LocationInfo getSourceLocation() {
        return sourceLocation;
    }

    public LocationInfo getDestinationLocation() {
        return destinationLocation;
    }

    public BondingProductModel getProduct() {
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

    public void setLocationTransferred(boolean locationTransferred) {
        this.locationTransferred = locationTransferred;
    }

    public void setSourceLocation(LocationInfo sourceLocation) {
        this.sourceLocation = sourceLocation;
    }

    public void setDestinationLocation(LocationInfo destinationLocation) {
        this.destinationLocation = destinationLocation;
    }

    public void setProduct(BondingProductModel product) {
        this.product = product;
    }


    // =========================================================
    // NESTED LOCATION MODEL
    // =========================================================

    /**
     * Small Reprocess-only location object.
     *
     * Backend JSON example:
     *
     * {
     *   "location_id": 10,
     *   "location_name": "Plant A",
     *   "location_code": "PA"
     * }
     */
    public static class LocationInfo {

        @SerializedName("location_id")
        private Long locationId;

        @SerializedName("location_name")
        private String locationName;

        @SerializedName("location_code")
        private String locationCode;


        public Long getLocationId() {
            return locationId;
        }

        public String getLocationName() {
            return locationName;
        }

        public String getLocationCode() {
            return locationCode;
        }


        public void setLocationId(Long locationId) {
            this.locationId = locationId;
        }

        public void setLocationName(String locationName) {
            this.locationName = locationName;
        }

        public void setLocationCode(String locationCode) {
            this.locationCode = locationCode;
        }


        @Override
        public String toString() {

            if (locationName == null || locationName.trim().isEmpty()) {
                return locationCode == null ? "" : locationCode;
            }

            if (locationCode != null && !locationCode.trim().isEmpty()) {
                return locationName + " (" + locationCode + ")";
            }

            return locationName;
        }
    }
}