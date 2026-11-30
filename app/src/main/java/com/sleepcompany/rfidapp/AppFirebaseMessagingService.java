package com.sleepcompany.rfidapp;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ApiService;
import com.sleepcompany.rfidapp.network.GenericResponse;
import com.sleepcompany.rfidapp.network.RegisterFcmTokenRequest;

import java.io.IOException;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AppFirebaseMessagingService
        extends FirebaseMessagingService {

    private static final String TAG = "AppFCM";

    /*
     * =========================================================
     * SHARED PREFERENCES
     * =========================================================
     */

    private static final String PREFS_NAME = "app_prefs";

    /*
     * Same license verification key used by LoginActivity.
     */
    private static final String KEY_LICENSE_VERIFIED =
            "license_verified";

    /*
     * Store the latest Firebase token locally.
     *
     * Firebase may generate the token BEFORE license creation /
     * verification, so we must not immediately send it to Laravel
     * on a fresh installation.
     */
    public static final String KEY_FCM_TOKEN =
            "fcm_token";

    /*
     * true means:
     *
     * We have a Firebase token that still needs to be registered
     * with the backend.
     */
    public static final String KEY_FCM_TOKEN_PENDING =
            "fcm_token_pending";


    // =========================================================
    // FCM TOKEN CREATED / REFRESHED
    // =========================================================

    @Override
    public void onNewToken(
            @NonNull String token
    ) {

        super.onNewToken(token);

        String cleanToken = token.trim();

        if (cleanToken.isEmpty()) {

            Log.w(
                    TAG,
                    "Firebase returned an empty FCM token."
            );

            return;
        }

        /*
         * Never print the complete token in Logcat.
         *
         * We only log its length for debugging.
         */
        Log.i(
                TAG,
                "New FCM token generated. length="
                        + cleanToken.length()
        );

        /*
         * Always save the newest token locally first.
         */
        saveTokenLocally(
                getApplicationContext(),
                cleanToken
        );

        /*
         * IMPORTANT:
         *
         * Fresh installation:
         *
         * license_verified = false
         *
         * Therefore we DO NOT call register-fcm-token yet.
         *
         * LoginActivity will verify/create the license first.
         */
        if (!isLicenseVerifiedLocally()) {

            Log.i(
                    TAG,
                    "License not verified yet. "
                            + "FCM token saved locally and registration deferred."
            );

            return;
        }

        /*
         * Device has already completed license verification previously.
         *
         * This normally happens when Firebase rotates/refreshed the token
         * on an already registered device.
         *
         * In that case it is safe to update the token on the backend.
         */
        Log.i(
                TAG,
                "Device is already license-verified. "
                        + "Sending refreshed FCM token to backend."
        );

        sendFcmTokenToServer(
                cleanToken
        );
    }


    // =========================================================
    // RECEIVE FCM MESSAGE
    // =========================================================

    @Override
    public void onMessageReceived(
            @NonNull RemoteMessage message
    ) {

        super.onMessageReceived(message);

        Log.i(
                TAG,
                "FCM message received."
        );

        /*
         * Do not unnecessarily dump full push payload contents.
         *
         * Logging the keys is enough for normal debugging.
         */
        Log.d(
                TAG,
                "FCM data keys="
                        + message.getData().keySet()
        );

        String type =
                message
                        .getData()
                        .get("type");

        if ("APP_UPDATE".equals(type)) {

            Log.i(
                    TAG,
                    "APP_UPDATE push received."
            );

            UpdateManager
                    .checkLatestApkAndDownload(
                            this
                    );
        }
    }


    // =========================================================
    // SEND TOKEN TO BACKEND
    // =========================================================

    private void sendFcmTokenToServer(
            @NonNull String token
    ) {

        Context appContext =
                getApplicationContext();

        String deviceId =
                LauncherActivity.getAndroidId(
                        appContext
                );

        if (deviceId.trim().isEmpty()) {

            Log.e(
                    TAG,
                    "ANDROID_ID unavailable. "
                            + "FCM token registration skipped."
            );

            /*
             * Token remains pending locally.
             */
            markTokenPending(
                    appContext,
                    true
            );

            return;
        }

        RegisterFcmTokenRequest request =
                new RegisterFcmTokenRequest(
                        deviceId,
                        token,
                        BuildConfig.VERSION_CODE,
                        Build.MANUFACTURER
                                + " "
                                + Build.MODEL,
                        Build.MODEL,
                        String.valueOf(
                                Build.VERSION.SDK_INT
                        )
                );

        ApiService apiService =
                ApiClient
                        .getPublicClient()
                        .create(
                                ApiService.class
                        );

        apiService
                .registerFcmToken(request)
                .enqueue(
                        new Callback<GenericResponse>() {

                            @Override
                            public void onResponse(
                                    @NonNull Call<GenericResponse> call,
                                    @NonNull Response<GenericResponse> response
                            ) {

                                GenericResponse body =
                                        response.body();

                                /*
                                 * Successful registration.
                                 */
                                if (response.isSuccessful()
                                        && body != null
                                        && body.isSuccess()) {

                                    markTokenPending(
                                            appContext,
                                            false
                                    );

                                    Log.i(
                                            TAG,
                                            "FCM token registered successfully "
                                                    + "with backend."
                                    );

                                    return;
                                }

                                /*
                                 * HTTP succeeded but backend returned
                                 * success=false.
                                 */
                                if (response.isSuccessful()) {

                                    String message =
                                            body != null
                                                    ? body.getMessage()
                                                    : "Empty server response";

                                    Log.w(
                                            TAG,
                                            "FCM registration rejected by backend: "
                                                    + message
                                    );

                                    markTokenPending(
                                            appContext,
                                            true
                                    );

                                    return;
                                }

                                /*
                                 * Laravel / HTTP error.
                                 *
                                 * Read error body because this is useful when
                                 * debugging errors such as validation errors.
                                 */
                                String errorBody =
                                        readErrorBody(response);

                                Log.e(
                                        TAG,
                                        "FCM registration failed. HTTP "
                                                + response.code()
                                                + " | body="
                                                + errorBody
                                );

                                /*
                                 * Keep token pending.
                                 *
                                 * LoginActivity / next valid session can retry.
                                 */
                                markTokenPending(
                                        appContext,
                                        true
                                );
                            }


                            @Override
                            public void onFailure(
                                    @NonNull Call<GenericResponse> call,
                                    @NonNull Throwable throwable
                            ) {

                                markTokenPending(
                                        appContext,
                                        true
                                );

                                String message =
                                        throwable.getMessage() != null
                                                ? throwable.getMessage()
                                                : throwable
                                                .getClass()
                                                .getSimpleName();

                                Log.e(
                                        TAG,
                                        "FCM registration network call failed: "
                                                + message,
                                        throwable
                                );
                            }
                        }
                );
    }


    // =========================================================
    // LICENSE STATE
    // =========================================================

    /**
     * This is only used to decide whether onNewToken() may send
     * the refreshed token immediately.
     *
     * Fresh installs return false.
     *
     * The authoritative license check still happens through
     * LoginActivity/backend.
     */
    private boolean isLicenseVerifiedLocally() {

        SharedPreferences prefs =
                getApplicationContext()
                        .getSharedPreferences(
                                PREFS_NAME,
                                Context.MODE_PRIVATE
                        );

        return prefs.getBoolean(
                KEY_LICENSE_VERIFIED,
                false
        );
    }


    // =========================================================
    // TOKEN STORAGE
    // =========================================================

    /**
     * Saves the latest Firebase token locally.
     *
     * Token is marked pending until Laravel confirms that it has
     * successfully stored it.
     */
    public static void saveTokenLocally(
            @NonNull Context context,
            @NonNull String token
    ) {

        String cleanToken =
                token.trim();

        if (cleanToken.isEmpty()) {
            return;
        }

        SharedPreferences prefs =
                context
                        .getApplicationContext()
                        .getSharedPreferences(
                                PREFS_NAME,
                                Context.MODE_PRIVATE
                        );

        prefs.edit()
                .putString(
                        KEY_FCM_TOKEN,
                        cleanToken
                )
                .putBoolean(
                        KEY_FCM_TOKEN_PENDING,
                        true
                )
                .apply();
    }


    /**
     * Returns the latest locally stored FCM token.
     */
    @NonNull
    public static String getSavedFcmToken(
            @NonNull Context context
    ) {

        SharedPreferences prefs =
                context
                        .getApplicationContext()
                        .getSharedPreferences(
                                PREFS_NAME,
                                Context.MODE_PRIVATE
                        );

        String token =
                prefs.getString(
                        KEY_FCM_TOKEN,
                        ""
                );

        if (token == null) {
            return "";
        }

        return token.trim();
    }


    /**
     * Returns true when the currently stored token still needs
     * to be registered with Laravel.
     */
    public static boolean isFcmTokenPending(
            @NonNull Context context
    ) {

        SharedPreferences prefs =
                context
                        .getApplicationContext()
                        .getSharedPreferences(
                                PREFS_NAME,
                                Context.MODE_PRIVATE
                        );

        return prefs.getBoolean(
                KEY_FCM_TOKEN_PENDING,
                false
        );
    }


    /**
     * Mark current token as registered or pending.
     */
    public static void markTokenPending(
            @NonNull Context context,
            boolean pending
    ) {

        SharedPreferences prefs =
                context
                        .getApplicationContext()
                        .getSharedPreferences(
                                PREFS_NAME,
                                Context.MODE_PRIVATE
                        );

        prefs.edit()
                .putBoolean(
                        KEY_FCM_TOKEN_PENDING,
                        pending
                )
                .apply();

        Log.d(
                TAG,
                "FCM token pending="
                        + pending
        );
    }


    /**
     * Clear the cached FCM state if ever required.
     *
     * Normally this should NOT be called during logout because
     * FCM registration belongs to the physical device, not the
     * logged-in user.
     */
    public static void clearStoredFcmToken(
            @NonNull Context context
    ) {

        SharedPreferences prefs =
                context
                        .getApplicationContext()
                        .getSharedPreferences(
                                PREFS_NAME,
                                Context.MODE_PRIVATE
                        );

        prefs.edit()
                .remove(
                        KEY_FCM_TOKEN
                )
                .remove(
                        KEY_FCM_TOKEN_PENDING
                )
                .apply();

        Log.i(
                TAG,
                "Locally stored FCM token state cleared."
        );
    }


    // =========================================================
    // HTTP ERROR HELPER
    // =========================================================

    @NonNull
    private String readErrorBody(
            @NonNull Response<?> response
    ) {

        if (response.errorBody() == null) {
            return "";
        }

        try {

            return response
                    .errorBody()
                    .string();

        } catch (IOException e) {

            Log.w(
                    TAG,
                    "Unable to read FCM registration error body.",
                    e
            );

            return "";
        }
    }
}