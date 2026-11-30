package com.sleepcompany.rfidapp.network;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Response used only for the dedicated Reprocess destination-location API.
 *
 * Endpoint:
 * GET products/reprocess/get-locations
 *
 * Backend returns:
 * - logged-in user's mapped plant as the default destination
 * - all active plants available for Reprocess destination selection
 *
 * This class is intentionally isolated from shared normal-flow models.
 */
public class ReprocessLocationsResponse {

    // =========================================================
    // BASIC RESPONSE
    // =========================================================

    @SerializedName("success")
    private boolean success;

    @SerializedName("message")
    private String message;


    // =========================================================
    // DEFAULT DESTINATION
    // =========================================================

    /**
     * Logged-in user's mapped plant.
     *
     * ReprocessActivity should select this location by default.
     */
    @SerializedName("default_location_id")
    private Long defaultLocationId;

    @SerializedName("default_location_name")
    private String defaultLocationName;


    // =========================================================
    // AVAILABLE DESTINATION PLANTS
    // =========================================================

    @SerializedName("locations")
    private List<LocationItem> locations;


    // =========================================================
    // GETTERS
    // =========================================================

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }

    public Long getDefaultLocationId() {
        return defaultLocationId;
    }

    public String getDefaultLocationName() {
        return defaultLocationName;
    }

    public List<LocationItem> getLocations() {
        return locations;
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

    public void setDefaultLocationId(Long defaultLocationId) {
        this.defaultLocationId = defaultLocationId;
    }

    public void setDefaultLocationName(String defaultLocationName) {
        this.defaultLocationName = defaultLocationName;
    }

    public void setLocations(List<LocationItem> locations) {
        this.locations = locations;
    }


    // =========================================================
    // LOCATION ITEM
    // =========================================================

    /**
     * One selectable Reprocess destination plant.
     *
     * Backend returns only active locations.
     */
    public static class LocationItem {

        @SerializedName("location_id")
        private Long locationId;

        @SerializedName("location_name")
        private String locationName;

        @SerializedName("location_code")
        private String locationCode;

        @SerializedName("address")
        private String address;

        @SerializedName("city")
        private String city;

        @SerializedName("state")
        private String state;

        @SerializedName("pincode")
        private String pincode;

        @SerializedName("status")
        private String status;


        // =====================================================
        // GETTERS
        // =====================================================

        public Long getLocationId() {
            return locationId;
        }

        public String getLocationName() {
            return locationName;
        }

        public String getLocationCode() {
            return locationCode;
        }

        public String getAddress() {
            return address;
        }

        public String getCity() {
            return city;
        }

        public String getState() {
            return state;
        }

        public String getPincode() {
            return pincode;
        }

        public String getStatus() {
            return status;
        }


        // =====================================================
        // SETTERS
        // =====================================================

        public void setLocationId(Long locationId) {
            this.locationId = locationId;
        }

        public void setLocationName(String locationName) {
            this.locationName = locationName;
        }

        public void setLocationCode(String locationCode) {
            this.locationCode = locationCode;
        }

        public void setAddress(String address) {
            this.address = address;
        }

        public void setCity(String city) {
            this.city = city;
        }

        public void setState(String state) {
            this.state = state;
        }

        public void setPincode(String pincode) {
            this.pincode = pincode;
        }

        public void setStatus(String status) {
            this.status = status;
        }


        // =====================================================
        // DISPLAY LABEL
        // =====================================================

        /**
         * Allows LocationItem to be used directly with an
         * ArrayAdapter / AutoCompleteTextView.
         *
         * Example:
         * Plant B (BLR)
         */
        @Override
        public String toString() {
            return locationName == null ? "" : locationName.trim();
        }
    }
}