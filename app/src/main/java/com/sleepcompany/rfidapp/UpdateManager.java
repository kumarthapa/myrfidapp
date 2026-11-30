package com.sleepcompany.rfidapp;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.util.Log;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ApiService;
import com.sleepcompany.rfidapp.network.LatestApkRequest;
import com.sleepcompany.rfidapp.network.LatestApkResponse;

import java.io.File;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class UpdateManager {

    private static final String TAG = "AppUpdate";

    private static final String PREFS = "update_prefs";

    private static final String KEY_APK_URL =
            "apk_url";

    private static final String KEY_APK_FILE_NAME =
            "apk_file_name";

    private static final String KEY_APK_LOCAL_URI =
            "apk_local_uri";

    private static final String KEY_DOWNLOAD_ID =
            "download_id";

    private static final String APK_MIME_TYPE =
            "application/vnd.android.package-archive";

    private static final String APK_FILE_PREFIX =
            "galla-rfid-app";

    private UpdateManager() {
        // Utility class
    }

    // ---------------------------------------------------------
    // CHECK LATEST VERSION
    // ---------------------------------------------------------

    public static void checkLatestApkAndDownload(
            Context context
    ) {
        Context appContext =
                context.getApplicationContext();

        String deviceId =
                LauncherActivity.getAndroidId(appContext);

        int currentVersion =
                BuildConfig.VERSION_CODE;

        Log.i(
                TAG,
                "Checking latest APK | device="
                        + deviceId
                        + " version="
                        + currentVersion
        );

        ApiService api = ApiClient
                .getPublicClient()
                .create(ApiService.class);

        LatestApkRequest request =
                new LatestApkRequest(
                        deviceId,
                        currentVersion
                );

        api.latestApk(request).enqueue(
                new Callback<LatestApkResponse>() {
                    @Override
                    public void onResponse(
                            Call<LatestApkResponse> call,
                            Response<LatestApkResponse> response
                    ) {
                        if (
                                !response.isSuccessful() ||
                                        response.body() == null
                        ) {
                            Log.w(
                                    TAG,
                                    "latestApk failed | HTTP="
                                            + response.code()
                            );
                            return;
                        }

                        LatestApkResponse body =
                                response.body();

                        Log.i(
                                TAG,
                                "latestApk response"
                                        + " | success="
                                        + body.isSuccess()
                                        + " updateRequired="
                                        + body.isUpdateRequired()
                                        + " latest="
                                        + body.getLatestVersionCode()
                                        + " apkUrl="
                                        + body.getApkUrl()
                        );

                        if (!body.isSuccess()) {
                            Log.w(
                                    TAG,
                                    "latestApk not successful: "
                                            + body.getMessage()
                            );
                            return;
                        }

                        if (!body.isUpdateRequired()) {
                            Log.i(
                                    TAG,
                                    "No update required."
                            );
                            return;
                        }

                        String apkUrl =
                                body.getApkUrl();

                        if (
                                apkUrl == null ||
                                        apkUrl.trim().isEmpty()
                        ) {
                            Log.w(
                                    TAG,
                                    "APK URL is empty"
                            );
                            return;
                        }

                        downloadApk(
                                appContext,
                                apkUrl.trim(),
                                body.getLatestVersionCode()
                        );
                    }

                    @Override
                    public void onFailure(
                            Call<LatestApkResponse> call,
                            Throwable throwable
                    ) {
                        Log.e(
                                TAG,
                                "latestApk API failed",
                                throwable
                        );
                    }
                }
        );
    }

    // ---------------------------------------------------------
    // DOWNLOAD APK
    // ---------------------------------------------------------

    private static void downloadApk(
            Context context,
            String apkUrl,
            int latestVersionCode
    ) {
        try {
            File downloadDirectory =
                    context.getExternalFilesDir(
                            Environment.DIRECTORY_DOWNLOADS
                    );

            if (downloadDirectory == null) {
                Log.e(
                        TAG,
                        "External download directory is null"
                );

                Toast.makeText(
                        context,
                        "Download directory is not available.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            if (
                    !downloadDirectory.exists() &&
                            !downloadDirectory.mkdirs()
            ) {
                Log.e(
                        TAG,
                        "Could not create download directory: "
                                + downloadDirectory.getAbsolutePath()
                );

                Toast.makeText(
                        context,
                        "Could not create download directory.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            /*
             * Remove previous APK copies such as:
             * galla-rfid-app.apk
             * galla-rfid-app-6.apk
             * galla-rfid-app-v14.apk
             */
            deleteOldDownloadedApks(
                    downloadDirectory
            );

            String fileName;

            if (latestVersionCode > 0) {
                fileName = APK_FILE_PREFIX
                        + "-v"
                        + latestVersionCode
                        + ".apk";
            } else {
                fileName = APK_FILE_PREFIX
                        + "-"
                        + System.currentTimeMillis()
                        + ".apk";
            }

            File destinationFile =
                    new File(
                            downloadDirectory,
                            fileName
                    );

            if (
                    destinationFile.exists() &&
                            !destinationFile.delete()
            ) {
                Log.e(
                        TAG,
                        "Could not remove existing APK: "
                                + destinationFile.getAbsolutePath()
                );

                Toast.makeText(
                        context,
                        "Could not replace the old update file.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            DownloadManager.Request request =
                    new DownloadManager.Request(
                            Uri.parse(apkUrl)
                    );

            request.setTitle(
                    "Downloading app update"
            );

            request.setDescription(
                    "Downloading latest RFID app update"
            );

            request.setNotificationVisibility(
                    DownloadManager.Request
                            .VISIBILITY_VISIBLE
            );

            request.setMimeType(
                    APK_MIME_TYPE
            );

            request.setAllowedOverMetered(true);
            request.setAllowedOverRoaming(true);

            request.setDestinationInExternalFilesDir(
                    context,
                    Environment.DIRECTORY_DOWNLOADS,
                    fileName
            );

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

            long downloadId =
                    downloadManager.enqueue(request);

            SharedPreferences preferences =
                    context.getSharedPreferences(
                            PREFS,
                            Context.MODE_PRIVATE
                    );

            boolean saved = preferences.edit()
                    .putString(
                            KEY_APK_URL,
                            apkUrl
                    )
                    .putString(
                            KEY_APK_FILE_NAME,
                            fileName
                    )
                    .remove(
                            KEY_APK_LOCAL_URI
                    )
                    .putLong(
                            KEY_DOWNLOAD_ID,
                            downloadId
                    )
                    .commit();

            Log.i(
                    TAG,
                    "APK download started"
                            + " | id="
                            + downloadId
                            + " file="
                            + fileName
                            + " preferencesSaved="
                            + saved
            );

            Toast.makeText(
                    context,
                    "App update downloading...",
                    Toast.LENGTH_LONG
            ).show();

        } catch (Exception exception) {
            Log.e(
                    TAG,
                    "downloadApk failed",
                    exception
            );

            Toast.makeText(
                    context,
                    "Update download failed: "
                            + exception.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    // ---------------------------------------------------------
    // DOWNLOAD INFORMATION
    // ---------------------------------------------------------

    public static long getSavedDownloadId(
            Context context
    ) {
        return context
                .getSharedPreferences(
                        PREFS,
                        Context.MODE_PRIVATE
                )
                .getLong(
                        KEY_DOWNLOAD_ID,
                        -1
                );
    }

    public static void saveDownloadedApkUri(
            Context context,
            String localUri
    ) {
        if (
                localUri == null ||
                        localUri.trim().isEmpty()
        ) {
            Log.w(
                    TAG,
                    "Downloaded APK local URI is empty"
            );
            return;
        }

        boolean saved = context
                .getSharedPreferences(
                        PREFS,
                        Context.MODE_PRIVATE
                )
                .edit()
                .putString(
                        KEY_APK_LOCAL_URI,
                        localUri
                )
                .commit();

        Log.i(
                TAG,
                "Downloaded APK URI saved"
                        + " | uri="
                        + localUri
                        + " saved="
                        + saved
        );
    }

    // ---------------------------------------------------------
    // INSTALL APK
    // ---------------------------------------------------------

    public static void installDownloadedApk(
            Context context
    ) {
        try {
            File apkFile =
                    resolveDownloadedApkFile(
                            context
                    );

            if (apkFile == null) {
                Log.e(
                        TAG,
                        "Could not resolve downloaded APK file"
                );

                Toast.makeText(
                        context,
                        "Downloaded APK file could not be found.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            if (!apkFile.exists()) {
                Log.e(
                        TAG,
                        "APK does not exist: "
                                + apkFile.getAbsolutePath()
                );

                Toast.makeText(
                        context,
                        "APK not found: "
                                + apkFile.getAbsolutePath(),
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            if (apkFile.length() <= 0) {
                Log.e(
                        TAG,
                        "APK file is empty: "
                                + apkFile.getAbsolutePath()
                );

                Toast.makeText(
                        context,
                        "Downloaded APK file is empty.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            /*
             * UpdateInstallActivity handles unknown-source
             * permission before calling this method.
             */
            if (
                    Build.VERSION.SDK_INT >=
                            Build.VERSION_CODES.O &&
                            !context.getPackageManager()
                                    .canRequestPackageInstalls()
            ) {
                Log.w(
                        TAG,
                        "Install unknown apps permission is not enabled"
                );

                Toast.makeText(
                        context,
                        "Enable install permission first.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            Uri apkUri;

            if (
                    Build.VERSION.SDK_INT >=
                            Build.VERSION_CODES.N
            ) {
                apkUri = FileProvider.getUriForFile(
                        context,
                        context.getPackageName()
                                + ".fileprovider",
                        apkFile
                );
            } else {
                apkUri = Uri.fromFile(
                        apkFile
                );
            }

            Log.i(
                    TAG,
                    "Opening Android package installer"
                            + " | file="
                            + apkFile.getAbsolutePath()
                            + " size="
                            + apkFile.length()
                            + " uri="
                            + apkUri
            );

            Intent installIntent =
                    new Intent(
                            Intent.ACTION_VIEW
                    );

            installIntent.setDataAndType(
                    apkUri,
                    APK_MIME_TYPE
            );

            installIntent.addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );

            installIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
            );

            if (
                    installIntent.resolveActivity(
                            context.getPackageManager()
                    ) == null
            ) {
                Log.e(
                        TAG,
                        "No package installer found"
                );

                Toast.makeText(
                        context,
                        "No APK installer is available.",
                        Toast.LENGTH_LONG
                ).show();

                return;
            }

            context.startActivity(
                    installIntent
            );

        } catch (Exception exception) {
            Log.e(
                    TAG,
                    "installDownloadedApk failed",
                    exception
            );

            Toast.makeText(
                    context,
                    "Install failed: "
                            + exception.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    // ---------------------------------------------------------
    // RESOLVE DOWNLOADED FILE
    // ---------------------------------------------------------

    private static File resolveDownloadedApkFile(
            Context context
    ) {
        SharedPreferences preferences =
                context.getSharedPreferences(
                        PREFS,
                        Context.MODE_PRIVATE
                );

        String localUri =
                preferences.getString(
                        KEY_APK_LOCAL_URI,
                        null
                );

        if (
                localUri != null &&
                        !localUri.trim().isEmpty()
        ) {
            try {
                Uri parsedUri =
                        Uri.parse(localUri);

                if (
                        "file".equalsIgnoreCase(
                                parsedUri.getScheme()
                        )
                ) {
                    String path =
                            parsedUri.getPath();

                    if (
                            path != null &&
                                    !path.trim().isEmpty()
                    ) {
                        File actualDownloadedFile =
                                new File(path);

                        if (
                                actualDownloadedFile
                                        .exists()
                        ) {
                            return actualDownloadedFile;
                        }

                        Log.w(
                                TAG,
                                "File from local URI does not exist: "
                                        + path
                        );
                    }
                }
            } catch (Exception exception) {
                Log.w(
                        TAG,
                        "Could not resolve local URI: "
                                + localUri,
                        exception
                );
            }
        }

        String fileName =
                preferences.getString(
                        KEY_APK_FILE_NAME,
                        null
                );

        if (
                fileName == null ||
                        fileName.trim().isEmpty()
        ) {
            Log.w(
                    TAG,
                    "APK file name is missing"
            );
            return null;
        }

        File downloadDirectory =
                context.getExternalFilesDir(
                        Environment.DIRECTORY_DOWNLOADS
                );

        if (downloadDirectory == null) {
            Log.e(
                    TAG,
                    "Download directory is null"
            );
            return null;
        }

        return new File(
                downloadDirectory,
                fileName
        );
    }

    // ---------------------------------------------------------
    // DELETE OLD APK FILES
    // ---------------------------------------------------------

    private static void deleteOldDownloadedApks(
            File downloadDirectory
    ) {
        File[] files =
                downloadDirectory.listFiles();

        if (files == null) {
            return;
        }

        for (File file : files) {
            String name =
                    file.getName().toLowerCase();

            if (
                    file.isFile() &&
                            name.startsWith(
                                    APK_FILE_PREFIX
                            ) &&
                            name.endsWith(".apk")
            ) {
                boolean deleted =
                        file.delete();

                Log.i(
                        TAG,
                        "Old APK cleanup"
                                + " | file="
                                + file.getAbsolutePath()
                                + " deleted="
                                + deleted
                );
            }
        }
    }
}