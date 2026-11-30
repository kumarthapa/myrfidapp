package com.sleepcompany.rfidapp.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;

import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ApiService;
import com.sleepcompany.rfidapp.network.LoginRequest;
import com.sleepcompany.rfidapp.network.LoginResponse;
import com.sleepcompany.rfidapp.network.ProductsRequest;
import com.sleepcompany.rfidapp.network.ProductsResponse;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Central source for login and product API data.
 *
 * All authentication and product data is loaded directly from the backend.
 * Network or server failures are returned to the caller as errors.
 */
public final class DataRepository {

    private static final String TAG = "DataRepository";

    private static volatile DataRepository instance;

    private final Context appContext;
    private final Handler mainHandler;

    private DataRepository(Context context) {
        appContext = context.getApplicationContext();
        mainHandler = new Handler(Looper.getMainLooper());
    }

    public static DataRepository getInstance(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context is required.");
        }

        if (instance == null) {
            synchronized (DataRepository.class) {
                if (instance == null) {
                    instance = new DataRepository(context);
                }
            }
        }

        return instance;
    }

    // ---------------------------------------------------------
    // LOGIN
    // ---------------------------------------------------------

    public void loginUser(
            String licenseKey,
            String username,
            String password,
            LoginCallback callback
    ) {
        if (callback == null) {
            Log.e(TAG, "Login callback is required.");
            return;
        }

        String cleanLicenseKey = safeTrim(licenseKey);
        String cleanUsername = safeTrim(username);
        String cleanPassword = password != null ? password : "";

        if (cleanUsername.isEmpty()) {
            notifyLoginError(callback, "Username is required.");
            return;
        }

        if (cleanPassword.isEmpty()) {
            notifyLoginError(callback, "Password is required.");
            return;
        }

        LoginRequest loginRequest = new LoginRequest(
                cleanLicenseKey,
                cleanUsername,
                cleanPassword
        );

        // Login is a public endpoint and must not depend on an existing token.
        ApiClient.getPublicClient()
                .create(ApiService.class)
                .loginUser(loginRequest)
                .enqueue(new Callback<LoginResponse>() {
                    @Override
                    public void onResponse(
                            @NonNull Call<LoginResponse> call,
                            @NonNull Response<LoginResponse> response
                    ) {
                        LoginResponse body = response.body();

                        if (response.isSuccessful()
                                && body != null
                                && body.isSuccess()
                                && body.getData() != null) {

                            String token = body.getToken();

                            if (TextUtils.isEmpty(token)) {
                                notifyLoginError(
                                        callback,
                                        "Token is missing from the login response."
                                );
                                return;
                            }

                            ApiClient.setToken(appContext, token);
                            notifyLoginSuccess(callback, body);
                            return;
                        }

                        notifyLoginError(
                                callback,
                                loginErrorMessage(response, body)
                        );
                    }

                    @Override
                    public void onFailure(
                            @NonNull Call<LoginResponse> call,
                            @NonNull Throwable throwable
                    ) {
                        Log.e(TAG, "Login API call failed.", throwable);

                        notifyLoginError(
                                callback,
                                "Network error: " + throwableMessage(throwable)
                        );
                    }
                });
    }

    // ---------------------------------------------------------
    // PRODUCTS
    // ---------------------------------------------------------

    public void fetchProducts(
            ProductsRequest productsRequest,
            ProductsCallback callback
    ) {
        if (callback == null) {
            Log.e(TAG, "Products callback is required.");
            return;
        }

        ProductsRequest request = productsRequest != null
                ? productsRequest
                : new ProductsRequest();

        ApiClient.getClient(appContext)
                .create(ApiService.class)
                .getProducts(request)
                .enqueue(new Callback<ProductsResponse>() {
                    @Override
                    public void onResponse(
                            @NonNull Call<ProductsResponse> call,
                            @NonNull Response<ProductsResponse> response
                    ) {
                        ProductsResponse body = response.body();

                        if (response.isSuccessful()
                                && body != null
                                && body.isSuccess()) {

                            notifyProductsSuccess(callback, body);
                            return;
                        }

                        if (response.code() == 401) {
                            notifyProductsError(
                                    callback,
                                    "Unauthorized. Please login again."
                            );
                            return;
                        }

                        if (body != null && !body.isSuccess()) {
                            String message = !TextUtils.isEmpty(body.getMessage())
                                    ? body.getMessage()
                                    : "The server rejected the products request.";

                            notifyProductsError(callback, message);
                            return;
                        }

                        notifyProductsError(
                                callback,
                                "Failed to fetch products. HTTP " + response.code()
                        );
                    }

                    @Override
                    public void onFailure(
                            @NonNull Call<ProductsResponse> call,
                            @NonNull Throwable throwable
                    ) {
                        Log.e(TAG, "Products API call failed.", throwable);

                        notifyProductsError(
                                callback,
                                "Network error: " + throwableMessage(throwable)
                        );
                    }
                });
    }

    // ---------------------------------------------------------
    // CALLBACK DELIVERY
    // ---------------------------------------------------------

    private void notifyLoginSuccess(
            LoginCallback callback,
            LoginResponse response
    ) {
        mainHandler.post(() -> callback.onSuccess(response, false));
    }

    private void notifyLoginError(
            LoginCallback callback,
            String message
    ) {
        mainHandler.post(() -> callback.onError(message));
    }

    private void notifyProductsSuccess(
            ProductsCallback callback,
            ProductsResponse response
    ) {
        mainHandler.post(() -> callback.onSuccess(response, false));
    }

    private void notifyProductsError(
            ProductsCallback callback,
            String message
    ) {
        mainHandler.post(() -> callback.onError(message));
    }

    // ---------------------------------------------------------
    // HELPERS
    // ---------------------------------------------------------

    private String loginErrorMessage(
            Response<LoginResponse> response,
            LoginResponse body
    ) {
        if (body != null && !TextUtils.isEmpty(body.getMessage())) {
            return body.getMessage();
        }

        if (response.code() == 401) {
            return "Authentication failed. Please check your credentials.";
        }

        if (response.code() == 403) {
            return "Login is not permitted for this user or device.";
        }

        return "Login failed. HTTP " + response.code();
    }

    private static String throwableMessage(Throwable throwable) {
        if (throwable == null || TextUtils.isEmpty(throwable.getMessage())) {
            return "Unable to connect to server";
        }

        return throwable.getMessage().trim();
    }

    private static String safeTrim(String value) {
        return value != null ? value.trim() : "";
    }

    // ---------------------------------------------------------
    // CALLBACK INTERFACES
    // ---------------------------------------------------------

    public interface LoginCallback {

        /**
         * Existing callback retained for source compatibility.
         */
        void onSuccess();

        /**
         * Extended callback retained for existing callers that need login data.
         * The boolean parameter remains only for source compatibility and is
         * always false in this online-only repository.
         */
        default void onSuccess(
                LoginResponse loginResponse,
                boolean legacySourceFlag
        ) {
            onSuccess();
        }

        void onError(String message);
    }

    public interface ProductsCallback {

        /**
         * Existing callback retained for source compatibility.
         */
        void onSuccess(ProductsResponse productsResponse);

        /**
         * Extended callback retained for existing callers.
         * The boolean parameter remains only for source compatibility and is
         * always false in this online-only repository.
         */
        default void onSuccess(
                ProductsResponse productsResponse,
                boolean legacySourceFlag
        ) {
            onSuccess(productsResponse);
        }

        void onError(String message);
    }

    /**
     * Clears the singleton reference on logout.
     */
    public static void clearInstance() {
        synchronized (DataRepository.class) {
            instance = null;
        }
    }
}