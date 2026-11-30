package com.sleepcompany.rfidapp.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.sleepcompany.rfidapp.BuildConfig;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Central Retrofit / OkHttp client.
 *
 * Provides:
 * - getClient(context) -> authenticated Retrofit client.
 * - getPublicClient()  -> public Retrofit client without Authorization header.
 *
 * Security:
 * - Authentication tokens are never written to Logcat.
 * - Request/response bodies and headers are not logged.
 * - Only BASIC HTTP logging is enabled in debug builds.
 *
 * Runtime behavior:
 * - The authenticated interceptor reads the latest saved token for every call.
 * - Existing Retrofit clients automatically use the latest saved token.
 * - Network timeouts prevent failed calls from hanging indefinitely.
 */
public final class ApiClient {

    private static final String TAG = "ApiClient";

    // =========================================================
    // API ENVIRONMENT SWITCH
    // =========================================================

    /*
     * MANUAL SWITCH
     *
     * true  = PRODUCTION
     *         https://apps.galla.ai/dev/api/
     *
     * false = NGROK
     *         https://d55f-59-96-15-58.ngrok-free.app/api/
     *
     * Change ONLY this value when you want to switch servers.
     */
    private static final boolean USE_PRODUCTION = true;

    /*
     * Current production URL.
     *
     * Later, when your actual production URL changes,
     * change only this URL.
     * Production url : https://apps.galla.ai/sleepcompany/auth/login
     * Dev url : https://apps.galla.ai/dev/api/
     */
    private static final String BASE_URL_PRODUCTION =
            "https://apps.galla.ai/dev/api/";

    /*
     * NGROK development/testing URL.
     */
    private static final String BASE_URL_NGROK =
            "https://1edf-59-96-13-172.ngrok-free.app/api/";

    // ---------------------------------------------------------
    // TOKEN STORAGE
    // ---------------------------------------------------------

    private static final String PREFS_NAME = "app_prefs";
    private static final String KEY_TOKEN = "auth_token";

    /**
     * Volatile because Retrofit callbacks and application threads may access
     * the token concurrently.
     */
    private static volatile String cachedToken;

    // ---------------------------------------------------------
    // RETROFIT SINGLETONS
    // ---------------------------------------------------------

    private static volatile Retrofit retrofitWithAuth;
    private static volatile Retrofit retrofitPublic;

    private static final Object AUTH_CLIENT_LOCK = new Object();
    private static final Object PUBLIC_CLIENT_LOCK = new Object();

    // ---------------------------------------------------------
    // NETWORK TIMEOUTS
    // ---------------------------------------------------------

    private static final long CONNECT_TIMEOUT_SECONDS = 20L;
    private static final long READ_TIMEOUT_SECONDS = 45L;
    private static final long WRITE_TIMEOUT_SECONDS = 45L;
    private static final long CALL_TIMEOUT_SECONDS = 60L;

    private ApiClient() {
        // Utility class; no instances.
    }

    // ---------------------------------------------------------
    // TOKEN MANAGEMENT
    // ---------------------------------------------------------

    /**
     * Saves the authentication token.
     *
     * The token itself is intentionally never logged.
     */
    public static void setToken(
            @NonNull Context context,
            @Nullable String authToken
    ) {

        String cleanToken =
                authToken == null
                        ? ""
                        : authToken.trim();

        if (cleanToken.isEmpty()) {

            Log.w(
                    TAG,
                    "Ignoring empty authentication token."
            );

            return;
        }

        Context appContext =
                context.getApplicationContext();

        SharedPreferences prefs =
                appContext.getSharedPreferences(
                        PREFS_NAME,
                        Context.MODE_PRIVATE
                );

        prefs.edit()
                .putString(KEY_TOKEN, cleanToken)
                .apply();

        cachedToken = cleanToken;

        /*
         * No Retrofit rebuild is required here.
         *
         * The auth interceptor calls getToken() for every request, so existing
         * Retrofit instances automatically use the newest token.
         */
        Log.d(
                TAG,
                "Authentication token saved."
        );
    }

    /**
     * Returns the current authentication token from memory
     * or SharedPreferences.
     */
    @Nullable
    public static String getToken(
            @NonNull Context context
    ) {

        String token = cachedToken;

        if (!TextUtils.isEmpty(token)) {
            return token;
        }

        Context appContext =
                context.getApplicationContext();

        SharedPreferences prefs =
                appContext.getSharedPreferences(
                        PREFS_NAME,
                        Context.MODE_PRIVATE
                );

        token =
                prefs.getString(
                        KEY_TOKEN,
                        null
                );

        if (token != null) {

            token = token.trim();

            if (token.isEmpty()) {
                token = null;
            }
        }

        cachedToken = token;

        return token;
    }

    /**
     * Removes the authentication token on logout.
     */
    public static void clearToken(
            @NonNull Context context
    ) {

        Context appContext =
                context.getApplicationContext();

        SharedPreferences prefs =
                appContext.getSharedPreferences(
                        PREFS_NAME,
                        Context.MODE_PRIVATE
                );

        prefs.edit()
                .remove(KEY_TOKEN)
                .apply();

        cachedToken = null;

        /*
         * Existing authenticated clients remain safe because the interceptor
         * reads the token dynamically and will simply omit Authorization.
         */
        Log.d(
                TAG,
                "Authentication token cleared."
        );
    }

    // =========================================================
    // ENVIRONMENT
    // =========================================================

    /**
     * Returns true when production URL is selected.
     */
    public static boolean isProduction() {
        return USE_PRODUCTION;
    }

    /**
     * Returns a readable environment name.
     */
    @NonNull
    public static String getEnvironmentName() {

        return USE_PRODUCTION
                ? "PRODUCTION"
                : "NGROK";
    }

    /**
     * Returns currently selected API base URL.
     *
     * Useful for debugging.
     */
    @NonNull
    public static String getCurrentBaseUrl() {
        return getBaseUrl();
    }

    /**
     * Rebuilds Retrofit instances on the next request.
     */
    public static void resetClients() {

        synchronized (ApiClient.class) {
            resetClientsInternal();
        }

        Log.d(
                TAG,
                "Retrofit clients reset."
        );
    }

    private static void resetClientsInternal() {

        retrofitWithAuth = null;
        retrofitPublic = null;
    }

    /**
     * Selects the URL based on USE_PRODUCTION.
     *
     * true  -> BASE_URL_PRODUCTION
     * false -> BASE_URL_NGROK
     */
    @NonNull
    private static String getBaseUrl() {

        return USE_PRODUCTION
                ? BASE_URL_PRODUCTION
                : BASE_URL_NGROK;
    }

    // ---------------------------------------------------------
    // AUTHENTICATED CLIENT
    // ---------------------------------------------------------

    /**
     * Returns the authenticated Retrofit client.
     *
     * Authorization is added only when a non-empty saved token exists.
     */
    @NonNull
    public static Retrofit getClient(
            @NonNull Context context
    ) {

        Retrofit localRetrofit =
                retrofitWithAuth;

        if (localRetrofit == null) {

            synchronized (AUTH_CLIENT_LOCK) {

                localRetrofit =
                        retrofitWithAuth;

                if (localRetrofit == null) {

                    Context appContext =
                            context.getApplicationContext();

                    OkHttpClient okHttpClient =
                            createBaseOkHttpBuilder()
                                    .addInterceptor(
                                            createAuthInterceptor(
                                                    appContext
                                            )
                                    )
                                    .build();

                    localRetrofit =
                            createRetrofit(
                                    okHttpClient
                            );

                    retrofitWithAuth =
                            localRetrofit;

                    Log.i(
                            TAG,
                            "Authenticated Retrofit client created. "
                                    + "Environment="
                                    + getEnvironmentName()
                    );
                }
            }
        }

        return localRetrofit;
    }

    // ---------------------------------------------------------
    // PUBLIC CLIENT
    // ---------------------------------------------------------

    /**
     * Returns a Retrofit client without Authorization.
     *
     * Use for endpoints such as:
     * - license verification
     * - login
     * - FCM registration when the backend route is public
     */
    @NonNull
    public static Retrofit getPublicClient() {

        Retrofit localRetrofit =
                retrofitPublic;

        if (localRetrofit == null) {

            synchronized (PUBLIC_CLIENT_LOCK) {

                localRetrofit =
                        retrofitPublic;

                if (localRetrofit == null) {

                    OkHttpClient okHttpClient =
                            createBaseOkHttpBuilder()
                                    .build();

                    localRetrofit =
                            createRetrofit(
                                    okHttpClient
                            );

                    retrofitPublic =
                            localRetrofit;

                    Log.i(
                            TAG,
                            "Public Retrofit client created. "
                                    + "Environment="
                                    + getEnvironmentName()
                    );
                }
            }
        }

        return localRetrofit;
    }

    // ---------------------------------------------------------
    // OKHTTP / RETROFIT BUILDERS
    // ---------------------------------------------------------

    @NonNull
    private static OkHttpClient.Builder createBaseOkHttpBuilder() {

        return new OkHttpClient.Builder()
                .connectTimeout(
                        CONNECT_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                )
                .readTimeout(
                        READ_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                )
                .writeTimeout(
                        WRITE_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                )
                .callTimeout(
                        CALL_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                )
                .retryOnConnectionFailure(true)
                .addInterceptor(
                        createSafeLoggingInterceptor()
                );
    }

    /**
     * Adds Authorization dynamically for each request.
     *
     * Using header() instead of addHeader() prevents duplicate Authorization
     * values if a Request is retried or rebuilt.
     */
    @NonNull
    private static Interceptor createAuthInterceptor(
            @NonNull Context appContext
    ) {

        return chain -> {

            Request originalRequest =
                    chain.request();

            Request.Builder requestBuilder =
                    originalRequest.newBuilder();

            String token =
                    getToken(appContext);

            if (!TextUtils.isEmpty(token)) {

                requestBuilder.header(
                        "Authorization",
                        "Bearer " + token
                );

            } else {

                /*
                 * Remove any stale Authorization value that may have been put on
                 * the original request manually.
                 */
                requestBuilder.removeHeader(
                        "Authorization"
                );
            }

            Request authenticatedRequest =
                    requestBuilder.build();

            try {

                Response response =
                        chain.proceed(
                                authenticatedRequest
                        );

                if (!response.isSuccessful()) {

                    Log.w(
                            TAG,
                            "Authenticated API HTTP "
                                    + response.code()
                                    + " for "
                                    + authenticatedRequest.method()
                                    + " "
                                    + authenticatedRequest
                                    .url()
                                    .encodedPath()
                    );
                }

                return response;

            } catch (IOException e) {

                Log.w(
                        TAG,
                        "Authenticated network call failed for "
                                + authenticatedRequest.method()
                                + " "
                                + authenticatedRequest
                                .url()
                                .encodedPath()
                                + ": "
                                + safeMessage(e)
                );

                throw e;
            }
        };
    }

    /**
     * Safe HTTP logging:
     *
     * BASIC logs only request method/URL and response status/timing.
     * It does NOT log Authorization headers, request bodies, passwords,
     * tokens, or API response bodies.
     */
    @NonNull
    private static HttpLoggingInterceptor
    createSafeLoggingInterceptor() {

        HttpLoggingInterceptor logging =
                new HttpLoggingInterceptor(
                        message ->
                                Log.d(
                                        TAG,
                                        message
                                )
                );

        logging.setLevel(
                BuildConfig.DEBUG
                        ? HttpLoggingInterceptor.Level.BASIC
                        : HttpLoggingInterceptor.Level.NONE
        );

        return logging;
    }

    // ---------------------------------------------------------
    // RETROFIT CREATION
    // ---------------------------------------------------------

    @NonNull
    private static Retrofit createRetrofit(
            @NonNull OkHttpClient client
    ) {

        String baseUrl =
                getBaseUrl();

        Log.i(
                TAG,
                "Creating Retrofit. Environment="
                        + getEnvironmentName()
                        + ", BaseUrl="
                        + baseUrl
        );

        return new Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(client)
                .addConverterFactory(
                        GsonConverterFactory.create()
                )
                .build();
    }

    // ---------------------------------------------------------
    // UTIL
    // ---------------------------------------------------------

    @NonNull
    private static String safeMessage(
            @Nullable Throwable throwable
    ) {

        if (throwable == null) {
            return "Unknown network error";
        }

        String message =
                throwable.getMessage();

        if (message == null
                || message.trim().isEmpty()) {

            return throwable
                    .getClass()
                    .getSimpleName();
        }

        return message.trim();
    }
}