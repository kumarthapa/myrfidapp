package com.sleepcompany.rfidapp;

import android.Manifest;
import android.app.DownloadManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Build;
import android.util.Log;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

public class UpdateDownloadReceiver
        extends BroadcastReceiver {

    private static final String TAG =
            "AppUpdateReceiver";

    public static final String INSTALL_CHANNEL_ID =
            "app_update_install";

    public static final int INSTALL_NOTIFICATION_ID =
            9001;

    @Override
    public void onReceive(
            Context context,
            Intent intent
    ) {
        if (
                intent == null ||
                        !DownloadManager.ACTION_DOWNLOAD_COMPLETE
                                .equals(intent.getAction())
        ) {
            return;
        }

        long completedDownloadId =
                intent.getLongExtra(
                        DownloadManager.EXTRA_DOWNLOAD_ID,
                        -1
                );

        long savedDownloadId =
                UpdateManager.getSavedDownloadId(
                        context
                );

        Log.i(
                TAG,
                "Download complete received"
                        + " | completed="
                        + completedDownloadId
                        + " saved="
                        + savedDownloadId
        );

        if (
                completedDownloadId == -1 ||
                        completedDownloadId != savedDownloadId
        ) {
            Log.i(
                    TAG,
                    "Ignoring unrelated download."
            );
            return;
        }

        DownloadManager downloadManager =
                (DownloadManager) context
                        .getSystemService(
                                Context.DOWNLOAD_SERVICE
                        );

        if (downloadManager == null) {
            Log.e(
                    TAG,
                    "DownloadManager is null"
            );
            return;
        }

        DownloadManager.Query query =
                new DownloadManager.Query();

        query.setFilterById(
                completedDownloadId
        );

        Cursor cursor = null;
        String localUri = null;

        try {
            cursor = downloadManager.query(
                    query
            );

            if (cursor == null) {
                Log.e(
                        TAG,
                        "Download query cursor is null"
                );
                return;
            }

            if (!cursor.moveToFirst()) {
                Log.e(
                        TAG,
                        "Download record not found"
                );
                return;
            }

            int statusIndex =
                    cursor.getColumnIndex(
                            DownloadManager.COLUMN_STATUS
                    );

            int reasonIndex =
                    cursor.getColumnIndex(
                            DownloadManager.COLUMN_REASON
                    );

            int localUriIndex =
                    cursor.getColumnIndex(
                            DownloadManager.COLUMN_LOCAL_URI
                    );

            if (statusIndex == -1) {
                Log.e(
                        TAG,
                        "Download status column is missing"
                );
                return;
            }

            int status =
                    cursor.getInt(statusIndex);

            int reason =
                    reasonIndex != -1
                            ? cursor.getInt(reasonIndex)
                            : 0;

            localUri =
                    localUriIndex != -1
                            ? cursor.getString(localUriIndex)
                            : null;

            Log.i(
                    TAG,
                    "Download result"
                            + " | status="
                            + status
                            + " reason="
                            + reason
                            + " localUri="
                            + localUri
            );

            if (
                    status !=
                            DownloadManager.STATUS_SUCCESSFUL
            ) {
                Log.e(
                        TAG,
                        "APK download failed"
                                + " | status="
                                + status
                                + " reason="
                                + reason
                );

                Toast.makeText(
                        context,
                        "APK download failed. Reason: "
                                + reason,
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

        } catch (Exception exception) {
            Log.e(
                    TAG,
                    "Failed to process completed download",
                    exception
            );

            Toast.makeText(
                    context,
                    "Could not process downloaded update.",
                    Toast.LENGTH_LONG
            ).show();

            return;

        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }

        /*
         * Save the exact URI reported by DownloadManager.
         * This prevents galla-rfid-app.apk versus
         * galla-rfid-app-6.apk filename mismatch.
         */
        if (
                localUri != null &&
                        !localUri.trim().isEmpty()
        ) {
            UpdateManager.saveDownloadedApkUri(
                    context,
                    localUri
            );
        } else {
            Log.w(
                    TAG,
                    "Download succeeded but local URI is empty. "
                            + "UpdateManager will use the saved filename."
            );
        }

        showInstallNotification(
                context
        );

        Toast.makeText(
                context,
                "Update downloaded. Tap the notification to install.",
                Toast.LENGTH_LONG
        ).show();
    }

    // ---------------------------------------------------------
    // INSTALL NOTIFICATION
    // ---------------------------------------------------------

    private void showInstallNotification(
            Context context
    ) {
        NotificationManager notificationManager =
                (NotificationManager) context
                        .getSystemService(
                                Context.NOTIFICATION_SERVICE
                        );

        if (notificationManager == null) {
            Log.e(
                    TAG,
                    "NotificationManager is null"
            );
            return;
        }

        if (
                Build.VERSION.SDK_INT >=
                        Build.VERSION_CODES.O
        ) {
            NotificationChannel channel =
                    new NotificationChannel(
                            INSTALL_CHANNEL_ID,
                            "App Updates",
                            NotificationManager
                                    .IMPORTANCE_HIGH
                    );

            channel.setDescription(
                    "Notifications for downloaded app updates"
            );

            notificationManager
                    .createNotificationChannel(channel);
        }

        if (
                Build.VERSION.SDK_INT >=
                        Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(
                    TAG,
                    "Notification permission is not granted"
            );

            Toast.makeText(
                    context,
                    "Update downloaded. Enable notification permission to install.",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        Intent installActivityIntent =
                new Intent(
                        context,
                        UpdateInstallActivity.class
                );

        installActivityIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK |
                        Intent.FLAG_ACTIVITY_CLEAR_TOP |
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
        );

        PendingIntent installPendingIntent =
                PendingIntent.getActivity(
                        context,
                        INSTALL_NOTIFICATION_ID,
                        installActivityIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT |
                                PendingIntent.FLAG_IMMUTABLE
                );

        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(
                        context,
                        INSTALL_CHANNEL_ID
                )
                        .setSmallIcon(
                                android.R.drawable
                                        .stat_sys_download_done
                        )
                        .setContentTitle(
                                "App update ready"
                        )
                        .setContentText(
                                "Download complete. Tap to install the update."
                        )
                        .setStyle(
                                new NotificationCompat
                                        .BigTextStyle()
                                        .bigText(
                                                "The latest RFID app update has been downloaded. Tap here to install it."
                                        )
                        )
                        .setPriority(
                                NotificationCompat
                                        .PRIORITY_HIGH
                        )
                        .setCategory(
                                NotificationCompat
                                        .CATEGORY_STATUS
                        )
                        .setAutoCancel(true)
                        .setOnlyAlertOnce(true)
                        .setContentIntent(
                                installPendingIntent
                        );

        try {
            notificationManager.notify(
                    INSTALL_NOTIFICATION_ID,
                    builder.build()
            );

            Log.i(
                    TAG,
                    "Install notification displayed"
            );

        } catch (SecurityException exception) {
            Log.e(
                    TAG,
                    "Could not display install notification",
                    exception
            );

            Toast.makeText(
                    context,
                    "Update downloaded, but notification permission is required.",
                    Toast.LENGTH_LONG
            ).show();
        }
    }
}