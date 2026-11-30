package com.sleepcompany.rfidapp.network;

import com.sleepcompany.rfidapp.model.DashboardResponse;
import com.sleepcompany.rfidapp.model.StagesStatusRequest;
import com.sleepcompany.rfidapp.model.UpdateProductDetailsRequest;
import com.sleepcompany.rfidapp.model.UpdateReprocessProductRequest;
import com.sleepcompany.rfidapp.model.UpdateStageRequest;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Query;

public interface ApiService {

    /*
     * =========================================================
     * LOGIN / AUTH
     * =========================================================
     */

    @POST("user/login")
    Call<LoginResponse> loginUser(
            @Body LoginRequest req
    );


    /*
     * =========================================================
     * DEVICE / LICENSE
     * =========================================================
     */

    @POST("device/verify-license")
    Call<LicenseResponse> verifyLicense(
            @Body LicenseRequest request
    );

    @POST("device/create-license")
    Call<LicenseResponse> createLicense(
            @Body CreateLicenseRequest request
    );

    @POST("device/check")
    Call<LicenseResponse> checkDevice(
            @Body DeviceCheckRequest request
    );


    /*
     * =========================================================
     * NORMAL PRODUCT / QC APIs
     * =========================================================
     *
     * IMPORTANT:
     * These APIs remain restricted to the logged-in user's plant.
     *
     * Do NOT use these APIs for cross-plant Reprocess lookup.
     * =========================================================
     */

    @POST("products/get-products")
    Call<ProductsResponse> getProducts(
            @Body ProductsRequest request
    );


    @POST("products/get-stages-and-status")
    Call<StagesStatusResponse> getStagesAndStatus(
            @Body StagesStatusRequest request
    );


    /*
     * Normal location-restricted RFID lookup.
     */
    @GET("products/get-product-details-by-tag-id")
    Call<TagResponse> getProductDetailsByTagId(
            @Query("tag_id") String tagId
    );


    /*
     * Normal QC stage update.
     *
     * Bonding QC
     * Tape Edge QC
     * Zip Cover QC
     * Packaging
     */
    @POST("products/update-product-stage")
    Call<TagResponse> updateProductStage(
            @Body UpdateStageRequest request
    );


    /*
     * Normal Bonding Plan products.
     *
     * Restricted to logged-in user's plant.
     */
    @POST("products/get-plan-products")
    Call<BondingResponse> getPlanProducts(
            @Body BondingProductsRequest request
    );


    /*
     * Normal QA update.
     */
    @POST("products/update-qa-code")
    Call<BondingResponse> updateQaCode(
            @Body BondingProductsRequest request
    );


    /*
     * Normal product-details edit.
     */
    @POST("products/update-product-details")
    Call<TagResponse> updateProductDetails(
            @Body UpdateProductDetailsRequest request
    );


    /*
     * =========================================================
     * REPROCESS APIs
     * =========================================================
     *
     * These APIs are handled by:
     *
     * ReprocessApiController
     *
     * Reprocess lookup is intentionally separate from normal
     * location-restricted product lookup.
     * =========================================================
     */


    /*
     * ---------------------------------------------------------
     * 1. GLOBAL REPROCESS RFID LOOKUP
     * ---------------------------------------------------------
     *
     * Example:
     *
     * Mattress currently belongs to Plant A.
     * User is logged in at Plant B.
     *
     * This API can still locate the mattress.
     *
     * IMPORTANT:
     * Lookup is READ-ONLY.
     * Scanning does NOT transfer the mattress.
     */
    @GET("products/reprocess/get-product-details-by-tag-id")
    Call<ReprocessProductResponse> getReprocessProductDetailsByTagId(
            @Query("tag_id") String tagId
    );


    /*
     * ---------------------------------------------------------
     * 2. GET REPROCESS DESTINATION PLANTS
     * ---------------------------------------------------------
     *
     * Returns:
     *
     * success
     * message
     * default_location_id
     * default_location_name
     * locations[]
     *
     * Default destination is the logged-in user's mapped plant.
     */
    @GET("products/reprocess/get-locations")
    Call<ReprocessLocationsResponse> getReprocessLocations();


    /*
     * ---------------------------------------------------------
     * 3. GET BONDING PLAN MODELS FOR DESTINATION PLANT
     * ---------------------------------------------------------
     *
     * location_id determines which plant's unused Bonding Plan
     * models should be returned.
     *
     * We intentionally reuse:
     *
     * BondingProductsRequest
     * BondingResponse
     *
     * because their request/response structure already matches
     * the Bonding Plan API.
     *
     * Shared classes are NOT modified.
     */
    @POST("products/reprocess/get-plan-products")
    Call<BondingResponse> getReprocessPlanProducts(
            @Query("location_id") long locationId,
            @Body BondingProductsRequest request
    );


    /*
     * ---------------------------------------------------------
     * 4. FINAL REPROCESS TRANSACTION
     * ---------------------------------------------------------
     *
     * Android sends:
     *
     * tag_id
     * product_name
     * sku
     * qa_code
     * lastCode
     * size
     * model
     * bonding_plan_product_id
     * destination_location_id
     * defects_points
     * remarks
     *
     * Backend handles:
     *
     * Packaging / PASS
     *        ↓
     * Reprocess / RETURN
     *
     * Same plant:
     * Plant A -> Plant A
     *
     * Cross plant:
     * Plant A -> Plant B
     *
     * Mattress ownership/location changes ONLY when this
     * transaction succeeds.
     */
    @POST("products/update-reprocess-product-stage")
    Call<ReprocessTagResponse> updateReprocessProductStage(
            @Body UpdateReprocessProductRequest request
    );


    /*
     * =========================================================
     * DASHBOARD
     * =========================================================
     */

    @GET("dashboard/summary")
    Call<DashboardResponse> getDashboardSummary();


    /*
     * =========================================================
     * FCM / DEVICE REGISTRATION / APP UPDATE
     * =========================================================
     */

    @POST("register-fcm-token")
    Call<GenericResponse> registerFcmToken(
            @Body RegisterFcmTokenRequest request
    );


    @POST("device-heartbeat")
    Call<GenericResponse> deviceHeartbeat(
            @Body DeviceHeartbeatRequest request
    );


    @POST("device/latest-apk")
    Call<LatestApkResponse> latestApk(
            @Body LatestApkRequest request
    );
}