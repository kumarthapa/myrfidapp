package com.sleepcompany.rfidapp;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

public class UpdateInstallActivity
        extends AppCompatActivity {

    private static final String TAG =
            "AppUpdateInstall";

    private boolean permissionRequestInProgress =
            false;

    private final ActivityResultLauncher<Intent>
            installPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts
                            .StartActivityForResult(),
                    result -> {
                        permissionRequestInProgress =
                                false;

                        if (canInstallUnknownApps()) {
                            Log.i(
                                    TAG,
                                    "Install permission granted"
                            );

                            startApkInstaller();
                        } else {
                            Log.w(
                                    TAG,
                                    "Install permission was not granted"
                            );

                            Toast.makeText(
                                    this,
                                    "Install permission not enabled.",
                                    Toast.LENGTH_LONG
                            ).show();

                            finish();
                        }
                    }
            );

    @Override
    protected void onCreate(
            @Nullable Bundle savedInstanceState
    ) {
        super.onCreate(savedInstanceState);

        Log.i(
                TAG,
                "UpdateInstallActivity opened"
        );

        cancelInstallNotification();

        checkPermissionAndInstall();
    }

    @Override
    protected void onNewIntent(
            Intent intent
    ) {
        super.onNewIntent(intent);

        setIntent(intent);

        Log.i(
                TAG,
                "UpdateInstallActivity received new intent"
        );

        cancelInstallNotification();

        checkPermissionAndInstall();
    }

    // ---------------------------------------------------------
    // CHECK INSTALL PERMISSION
    // ---------------------------------------------------------

    private void checkPermissionAndInstall() {
        if (canInstallUnknownApps()) {
            Log.i(
                    TAG,
                    "Install permission is available"
            );

            startApkInstaller();
            return;
        }

        requestInstallPermission();
    }

    private boolean canInstallUnknownApps() {
        if (
                Build.VERSION.SDK_INT <
                        Build.VERSION_CODES.O
        ) {
            return true;
        }

        return getPackageManager()
                .canRequestPackageInstalls();
    }

    // ---------------------------------------------------------
    // REQUEST UNKNOWN APPS PERMISSION
    // ---------------------------------------------------------

    private void requestInstallPermission() {
        if (permissionRequestInProgress) {
            return;
        }

        try {
            Intent permissionIntent =
                    new Intent(
                            Settings
                                    .ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse(
                                    "package:"
                                            + getPackageName()
                            )
                    );

            if (
                    permissionIntent.resolveActivity(
                            getPackageManager()
                    ) == null
            ) {
                Log.e(
                        TAG,
                        "Unknown app settings screen is unavailable"
                );

                Toast.makeText(
                        this,
                        "Install permission settings are not available.",
                        Toast.LENGTH_LONG
                ).show();

                finish();
                return;
            }

            permissionRequestInProgress = true;

            Log.i(
                    TAG,
                    "Opening install unknown apps settings"
            );

            Toast.makeText(
                    this,
                    "Allow this app to install updates.",
                    Toast.LENGTH_LONG
            ).show();

            installPermissionLauncher.launch(
                    permissionIntent
            );

        } catch (Exception exception) {
            permissionRequestInProgress = false;

            Log.e(
                    TAG,
                    "Failed to open install permission settings",
                    exception
            );

            Toast.makeText(
                    this,
                    "Could not open install permission: "
                            + exception.getMessage(),
                    Toast.LENGTH_LONG
            ).show();

            finish();
        }
    }

    // ---------------------------------------------------------
    // OPEN PACKAGE INSTALLER
    // ---------------------------------------------------------

    private void startApkInstaller() {
        try {
            Log.i(
                    TAG,
                    "Starting Android package installer"
            );

            UpdateManager.installDownloadedApk(
                    this
            );

        } catch (Exception exception) {
            Log.e(
                    TAG,
                    "Could not start package installer",
                    exception
            );

            Toast.makeText(
                    this,
                    "Could not start installer: "
                            + exception.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }

        finish();
    }

    // ---------------------------------------------------------
    // REMOVE INSTALL NOTIFICATION
    // ---------------------------------------------------------

    private void cancelInstallNotification() {
        NotificationManager notificationManager =
                (NotificationManager) getSystemService(
                        Context.NOTIFICATION_SERVICE
                );

        if (notificationManager != null) {
            notificationManager.cancel(
                    UpdateDownloadReceiver
                            .INSTALL_NOTIFICATION_ID
            );
        }
    }
}