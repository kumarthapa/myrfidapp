package com.sleepcompany.rfidapp;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.sleepcompany.rfidapp.network.ApiClient;

public class LauncherActivity extends AppCompatActivity {

    public static final String EXTRA_NEXT_SCREEN = "next_screen";

    private static final String TAG = "LauncherActivity";
    private static final int REQ_NOTIFICATION_PERMISSION = 2001;

    private boolean redirected = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_launcher);

        /*
         * =========================================================
         * LAUNCHER
         * =========================================================
         *
         * IMPORTANT:
         *
         * FCM registration must NOT happen here.
         *
         * On a fresh install:
         *
         * LauncherActivity
         *      ↓
         * Login / License flow
         *      ↓
         * Device license verified / created
         *      ↓
         * FCM token registered with backend
         *
         * This prevents register-fcm-token from trying to create
         * device_registrations before a license_key exists.
         *
         * API environment is controlled only by ApiClient.java.
         */

        Log.i(
                TAG,
                "Launcher started. environment="
                        + ApiClient.getEnvironmentName()
                        + ", versionCode="
                        + BuildConfig.VERSION_CODE
        );

        /*
         * DO NOT call:
         *
         * fetchAndRegisterFcmToken();
         *
         * FCM registration will be triggered later after successful
         * license check / license verification / license creation.
         */

        boolean permissionRequested =
                requestNotificationPermissionIfNeeded();

        if (!permissionRequested) {
            redirectToNext();
        }
    }


    // =========================================================
    // ANDROID 13+ NOTIFICATION PERMISSION
    // =========================================================

    private boolean requestNotificationPermissionIfNeeded() {

        /*
         * Android versions below Android 13 do not require
         * POST_NOTIFICATIONS runtime permission.
         */
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return false;
        }

        /*
         * Permission already granted.
         */
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED) {

            Log.d(
                    TAG,
                    "Notification permission already granted."
            );

            return false;
        }

        /*
         * Request permission.
         *
         * Notification permission is independent from licensing.
         * Even if permission is denied, the app must still continue
         * to the login/license flow.
         */
        try {

            ActivityCompat.requestPermissions(
                    this,
                    new String[]{
                            Manifest.permission.POST_NOTIFICATIONS
                    },
                    REQ_NOTIFICATION_PERMISSION
            );

            return true;

        } catch (Exception e) {

            Log.e(
                    TAG,
                    "Unable to request notification permission.",
                    e
            );

            /*
             * Do not block app startup.
             */
            return false;
        }
    }


    // =========================================================
    // NOTIFICATION PERMISSION RESULT
    // =========================================================

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults
    ) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                grantResults
        );

        if (requestCode != REQ_NOTIFICATION_PERMISSION) {
            return;
        }

        if (grantResults.length > 0
                && grantResults[0]
                == PackageManager.PERMISSION_GRANTED) {

            Log.i(
                    TAG,
                    "Notification permission granted."
            );

        } else {

            Log.w(
                    TAG,
                    "Notification permission denied."
            );
        }

        /*
         * Permission result must never block license/login flow.
         */
        redirectToNext();
    }


    // =========================================================
    // AUTO REDIRECT
    // =========================================================

    private void redirectToNext() {

        /*
         * Prevent duplicate navigation.
         */
        if (redirected
                || isFinishing()
                || isDestroyed()) {

            return;
        }

        redirected = true;

        /*
         * Some flows may intentionally start LauncherActivity
         * and request another destination.
         */
        String nextScreen =
                getIntent()
                        .getStringExtra(
                                EXTRA_NEXT_SCREEN
                        );

        if (nextScreen != null
                && !nextScreen.trim().isEmpty()) {

            try {

                Class<?> targetClass =
                        Class.forName(
                                nextScreen.trim()
                        );

                Log.i(
                        TAG,
                        "Opening requested next screen: "
                                + nextScreen
                );

                startActivity(
                        new Intent(
                                this,
                                targetClass
                        )
                );

                finish();

                return;

            } catch (Exception e) {

                Log.w(
                        TAG,
                        "Failed to open requested next screen: "
                                + nextScreen,
                        e
                );
            }
        }

        /*
         * Default application flow:
         *
         * Launcher
         *    ↓
         * LoginActivity
         *    ↓
         * LoginActivity / license logic checks whether the
         * device has a valid license.
         *
         * FCM registration will happen only after the license
         * has successfully been verified/created.
         */

        Log.i(
                TAG,
                "Opening LoginActivity."
        );

        startActivity(
                new Intent(
                        this,
                        LoginActivity.class
                )
        );

        finish();
    }


    // =========================================================
    // DEVICE ID
    // =========================================================

    /**
     * Returns Android Secure ID used by the backend as device_id.
     *
     * This method remains public because other activities/services
     * may reuse the same device identifier when:
     *
     * - checking license
     * - creating license
     * - verifying license
     * - registering FCM
     * - sending heartbeat
     * - checking APK updates
     */
    @NonNull
    public static String getAndroidId(
            Context context
    ) {

        if (context == null) {

            Log.e(
                    TAG,
                    "getAndroidId called with null context."
            );

            return "";
        }

        try {

            String androidId =
                    Settings.Secure.getString(
                            context.getContentResolver(),
                            Settings.Secure.ANDROID_ID
                    );

            if (androidId == null) {

                Log.e(
                        TAG,
                        "ANDROID_ID returned null."
                );

                return "";
            }

            String cleanDeviceId =
                    androidId.trim();

            if (cleanDeviceId.isEmpty()) {

                Log.e(
                        TAG,
                        "ANDROID_ID returned empty value."
                );

                return "";
            }

            return cleanDeviceId;

        } catch (Exception e) {

            Log.e(
                    TAG,
                    "Unable to read ANDROID_ID.",
                    e
            );

            return "";
        }
    }
}