package com.sleepcompany.rfidapp;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.seuic.uhf.UHFService;
import com.sleepcompany.rfidapp.util.PrefHelper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.navigation.NavigationView;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.button.MaterialButton;
import com.google.gson.Gson;
import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ApiService;
import com.sleepcompany.rfidapp.network.CreateLicenseRequest;
import com.sleepcompany.rfidapp.network.DeviceCheckRequest;
import com.sleepcompany.rfidapp.network.GenericResponse;
import com.sleepcompany.rfidapp.network.LicenseRequest;
import com.sleepcompany.rfidapp.network.LicenseResponse;
import com.sleepcompany.rfidapp.network.LoginRequest;
import com.sleepcompany.rfidapp.network.LoginResponse;
import com.sleepcompany.rfidapp.network.RegisterFcmTokenRequest;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * LoginActivity for the online-only application.
 *
 * Production rule:
 * - Login always goes through the backend API.
 * - A successfully verified license is remembered across app restarts.
 * - Remembered username/password are only a UI convenience; they are never used
 *   to authenticate locally.
 */
public class LoginActivity extends AppCompatActivity {

    private static final String ACT_TAG = "LoginActivity";

    private UHFService mDevice;

    // UI refs
    private TextInputEditText usernameInput, passwordInput;
    private TextInputLayout usernameLayout, passwordLayout;
    private MaterialCheckBox rememberMe;
    private MaterialButton loginBtn;

    // Shared preferences / keys
    private SharedPreferences prefs;
    private static final String PREFS_NAME = "app_prefs";
    private static final String KEY_REMEMBER = "remember_me";
    private static final String KEY_SAVED_USER = "saved_user";
    private static final String KEY_SAVED_PASS = "saved_pass";
    private static final String KEY_LICENSE_VERIFIED = "license_verified";
    private static final String KEY_LICENSE_KEY = "license_key";
    private static final String KEY_LICENSE_END_DATE = "license_end_date";

    // License verification state for the current activity instance.
    private boolean licenseVerifiedForSession = false;

    // Prevent duplicate FCM registration calls while one is already running.
    private boolean fcmRegistrationInProgress = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        // If there is a pending update from LauncherActivity, hand off to Launcher first
        SharedPreferences updatePrefs = getSharedPreferences("update_prefs", MODE_PRIVATE);
        boolean pendingUpdate = updatePrefs.getBoolean("pending_update", false);
        if (pendingUpdate) {
            Log.i(ACT_TAG, "Pending update detected ? redirecting to LauncherActivity before login");
            Intent i = new Intent(this, LauncherActivity.class);
            i.putExtra(LauncherActivity.EXTRA_NEXT_SCREEN, LoginActivity.class.getName());
            startActivity(i);
            finish();
            return;
        }

        bindViews();

        // Initialize UHFService
        try {
            mDevice = UHFService.getInstance(LoginActivity.this);
            if (mDevice == null) {
                throw new Exception("UHF hardware not available on this device");
            }
        } catch (Exception e) {
            mDevice = null;
            Toast.makeText(this, "? This device does not support UHF RFID scanning.", Toast.LENGTH_LONG).show();
            Log.w(ACT_TAG, "UHF not available: " + e.getMessage());
            finish();
            return;
        }

        // Footer info
        TextView tvInfo = findViewById(R.id.tvAppInfo);
        if (tvInfo != null) {
            String version = BuildConfig.VERSION_NAME;
            if (version.contains("-")) {
                version = version.substring(0, version.indexOf("-"));
            }

            String deviceId = getAndroidId(this);
            tvInfo.setText("POWERED BY Galla | Version: " + version + " / DID: " + deviceId);
        }

        restoreSavedCredentialsIfAny();

        // Online license check
        checkLicenseOnStart();

        // Login button
        loginBtn.setOnClickListener(v -> attemptLogin());
    }

    private void bindViews() {
        usernameLayout = findViewById(R.id.usernameLayout);
        passwordLayout = findViewById(R.id.passwordLayout);
        usernameInput = findViewById(R.id.usernameInput);
        passwordInput = findViewById(R.id.passwordInput);
        rememberMe = findViewById(R.id.rememberMe);
        loginBtn = findViewById(R.id.loginBtn);
    }

    private void restoreSavedCredentialsIfAny() {
        if (prefs.getBoolean(KEY_REMEMBER, false)) {
            usernameInput.setText(prefs.getString(KEY_SAVED_USER, ""));
            passwordInput.setText(prefs.getString(KEY_SAVED_PASS, ""));
            rememberMe.setChecked(true);
            Log.d(ACT_TAG, "Restored remembered credentials.");
        }
    }

    // ---------------------------------------------------------------------
    // License helpers
    // ---------------------------------------------------------------------

    private void checkLicenseOnStart() {
        String savedLicenseKey = prefs.getString(KEY_LICENSE_KEY, "").trim();

        boolean savedVerified =
                prefs.getBoolean(KEY_LICENSE_VERIFIED, false)
                        || PrefHelper.isLicenseVerified(this);

        // Restore a license that was already verified successfully.
        // Login still goes to the backend and sends this license key, so the
        // backend remains authoritative for invalid/inactive/expired licenses.
        if (savedVerified && !TextUtils.isEmpty(savedLicenseKey)) {
            licenseVerifiedForSession = true;

            if (loginBtn != null) {
                loginBtn.setEnabled(true);
            }

            Log.i(
                    ACT_TAG,
                    "Previously verified license restored. Skipping startup license popup."
            );
            return;
        }

        // No saved verified license exists. Verify/check with the backend.
        licenseVerifiedForSession = false;

        if (loginBtn != null) {
            loginBtn.setEnabled(false);
        }

        String androidId = getAndroidId(this);
        if (TextUtils.isEmpty(androidId)) {
            Log.w(ACT_TAG, "ANDROID_ID not available - showing license dialog");
            showLicenseDialog(false, savedLicenseKey);
            return;
        }

        checkDeviceWithServer(androidId, (ok, message, data) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }

            if (ok && data != null) {
                String status = data.status != null
                        ? data.status.toUpperCase()
                        : "UNKNOWN";

                if ("ACTIVE".equals(status)) {
                    String licenseKey = data.licenseKey != null
                            ? data.licenseKey
                            : savedLicenseKey;

                    String endDate = data.endDate != null
                            ? data.endDate
                            : prefs.getString(KEY_LICENSE_END_DATE, "");

                    setLicenseVerifiedLocal(licenseKey, endDate);

                    if (loginBtn != null) {
                        loginBtn.setEnabled(true);
                    }

                    /*
                     * The backend has confirmed that this device already has
                     * an ACTIVE license record. It is now safe to attach/update
                     * the FCM token for this existing device_registration row.
                     */
                    registerFcmAfterVerifiedLicense("device_check_active");

                    Log.i(ACT_TAG, "Device license verified ACTIVE with server");
                    return;
                }

                markLicenseUnverified();

                if ("INACTIVE".equals(status) || "EXPIRE".equals(status)) {
                    showLicenseDialog(true, data.licenseKey);
                    return;
                }

                showLicenseDialog(false, savedLicenseKey);
                return;
            }

            markLicenseUnverified();

            String errorMessage = message == null || message.trim().isEmpty()
                    ? "Unable to verify device license. Check internet connection."
                    : message.trim();

            Toast.makeText(
                    LoginActivity.this,
                    errorMessage,
                    Toast.LENGTH_LONG
            ).show();

            showLicenseDialog(false, savedLicenseKey);
        }));
    }

    private boolean isLicenseVerified() {
        return licenseVerifiedForSession;
    }

    private void markLicenseUnverified() {
        licenseVerifiedForSession = false;

        prefs.edit()
                .putBoolean(KEY_LICENSE_VERIFIED, false)
                .apply();

        PrefHelper.setLicenseVerified(this, false);
    }

    private void setLicenseVerifiedLocal(String licenseKey, String endDate) {
        licenseVerifiedForSession = true;

        prefs.edit()
                .putBoolean(KEY_LICENSE_VERIFIED, true)
                .putString(KEY_LICENSE_KEY, licenseKey)
                .putString(KEY_LICENSE_END_DATE, endDate)
                .apply();

        PrefHelper.setLicenseVerified(this, true);
        PrefHelper.saveLicenseInfo(this, licenseKey, endDate);

        Log.d(
                ACT_TAG,
                "Server-verified license stored: key=" + licenseKey + " endDate=" + endDate
        );
    }

    // ---------------------------------------------------------------------
    // FCM registration after successful license verification
    // ---------------------------------------------------------------------

    /**
     * Fetches the current Firebase token and sends it to the backend only
     * after this activity has a verified license.
     *
     * IMPORTANT:
     * - Never call this before the license/device record exists.
     * - Fresh installs must complete the license flow first.
     * - Failure to register FCM must not block login or normal app usage.
     */
    private void registerFcmAfterVerifiedLicense(@NonNull String reason) {

        if (!isLicenseVerified()) {
            Log.w(
                    ACT_TAG,
                    "Skipping FCM registration because license is not verified. reason="
                            + reason
            );
            return;
        }

        if (fcmRegistrationInProgress) {
            Log.d(
                    ACT_TAG,
                    "FCM registration already in progress. reason="
                            + reason
            );
            return;
        }

        final String deviceId = getAndroidId(this);

        if (TextUtils.isEmpty(deviceId)) {
            Log.e(
                    ACT_TAG,
                    "Skipping FCM registration because ANDROID_ID is empty. reason="
                            + reason
            );
            return;
        }

        fcmRegistrationInProgress = true;

        FirebaseMessaging.getInstance()
                .getToken()
                .addOnCompleteListener(task -> {

                    if (!task.isSuccessful()) {
                        fcmRegistrationInProgress = false;

                        Log.w(
                                ACT_TAG,
                                "Unable to fetch FCM token after license verification. reason="
                                        + reason,
                                task.getException()
                        );
                        return;
                    }

                    String firebaseToken = task.getResult();

                    if (firebaseToken == null
                            || firebaseToken.trim().isEmpty()) {

                        fcmRegistrationInProgress = false;

                        Log.w(
                                ACT_TAG,
                                "Firebase returned an empty FCM token. reason="
                                        + reason
                        );
                        return;
                    }

                    RegisterFcmTokenRequest request =
                            new RegisterFcmTokenRequest(
                                    deviceId,
                                    firebaseToken.trim(),
                                    BuildConfig.VERSION_CODE,
                                    Build.MANUFACTURER + " " + Build.MODEL,
                                    Build.MODEL,
                                    String.valueOf(Build.VERSION.SDK_INT)
                            );

                    ApiClient.getPublicClient()
                            .create(ApiService.class)
                            .registerFcmToken(request)
                            .enqueue(new Callback<GenericResponse>() {

                                @Override
                                public void onResponse(
                                        @NonNull Call<GenericResponse> call,
                                        @NonNull Response<GenericResponse> response
                                ) {

                                    fcmRegistrationInProgress = false;

                                    GenericResponse body = response.body();

                                    if (response.isSuccessful()
                                            && body != null
                                            && body.isSuccess()) {

                                        Log.i(
                                                ACT_TAG,
                                                "FCM token registered after verified license. reason="
                                                        + reason
                                        );

                                        return;
                                    }

                                    if (response.isSuccessful()) {

                                        String message =
                                                body != null
                                                        && body.getMessage() != null
                                                        ? body.getMessage()
                                                        : "Server returned an empty response";

                                        Log.w(
                                                ACT_TAG,
                                                "FCM registration rejected after verified license. "
                                                        + "reason="
                                                        + reason
                                                        + ", message="
                                                        + message
                                        );

                                        return;
                                    }

                                    String errorBody = "";

                                    try {
                                        if (response.errorBody() != null) {
                                            errorBody =
                                                    response.errorBody().string();
                                        }
                                    } catch (Exception ignored) {
                                    }

                                    Log.e(
                                            ACT_TAG,
                                            "FCM registration failed after verified license. "
                                                    + "reason="
                                                    + reason
                                                    + ", HTTP="
                                                    + response.code()
                                                    + ", body="
                                                    + errorBody
                                    );
                                }

                                @Override
                                public void onFailure(
                                        @NonNull Call<GenericResponse> call,
                                        @NonNull Throwable throwable
                                ) {

                                    fcmRegistrationInProgress = false;

                                    Log.e(
                                            ACT_TAG,
                                            "FCM registration network failure after verified license. reason="
                                                    + reason,
                                            throwable
                                    );
                                }
                            });
                });
    }


    // ---------------------------------------------------------------------
    // Login flow
    // ---------------------------------------------------------------------

    private void attemptLogin() {
        if (!isLicenseVerified()) {
            Toast.makeText(
                    this,
                    "License verification with the server is required before login.",
                    Toast.LENGTH_LONG
            ).show();

            showLicenseDialog(
                    false,
                    prefs.getString(KEY_LICENSE_KEY, "")
            );
            return;
        }

        usernameLayout.setError(null);
        passwordLayout.setError(null);

        String username = usernameInput.getText() == null
                ? ""
                : usernameInput.getText().toString().trim();

        String password = passwordInput.getText() == null
                ? ""
                : passwordInput.getText().toString().trim();

        if (TextUtils.isEmpty(username)) {
            usernameLayout.setError("Username is required");
            return;
        }

        if (TextUtils.isEmpty(password)) {
            passwordLayout.setError("Password is required");
            return;
        }

        loginBtn.setEnabled(false);
        loginOnline(username, password);
    }

    private void loginOnline(String username, String password) {
        String savedLicenseKey = prefs.getString(KEY_LICENSE_KEY, "").trim();
        LoginRequest loginReq = new LoginRequest(savedLicenseKey, username, password);

        ApiService apiService = ApiClient.getPublicClient().create(ApiService.class);
        apiService.loginUser(loginReq).enqueue(new Callback<LoginResponse>() {
            @Override
            public void onResponse(
                    Call<LoginResponse> call,
                    Response<LoginResponse> response
            ) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                loginBtn.setEnabled(true);

                try {
                    if (response.isSuccessful() && response.body() != null) {
                        handleSuccessfulLogin(
                                response.body(),
                                username,
                                password
                        );
                        return;
                    }

                    if (response.errorBody() != null) {
                        String raw = response.errorBody().string();
                        Log.d(ACT_TAG, "Login API errorBody: " + raw);

                        if (response.code() == 404
                                && raw.contains("Invalid license key")) {

                            markLicenseUnverified();
                            showLicenseDialog(false, null);
                            return;
                        }

                        if (raw.contains("Invalid license key")
                                || raw.contains("License is inactive")
                                || raw.contains("License expired")
                                || raw.toLowerCase().contains("license")) {

                            markLicenseUnverified();

                            try {
                                JSONObject jo = new JSONObject(raw);
                                String msg = jo.has("message")
                                        ? jo.getString("message")
                                        : raw;
                                passwordLayout.setError(msg);
                            } catch (Exception ex) {
                                passwordLayout.setError(raw);
                            }
                            return;
                        }

                        try {
                            LoginResponse parsed =
                                    new Gson().fromJson(raw, LoginResponse.class);

                            if (parsed != null) {
                                if (parsed.isSuccess()) {
                                    handleSuccessfulLogin(
                                            parsed,
                                            username,
                                            password
                                    );
                                } else {
                                    passwordLayout.setError(
                                            parsed.getMessage() != null
                                                    ? parsed.getMessage()
                                                    : "Login failed"
                                    );
                                }
                                return;
                            }
                        } catch (Exception ignored) {
                        }

                        passwordLayout.setError(
                                "Login failed. Code: " + response.code()
                        );
                        return;
                    }

                    passwordLayout.setError(
                            "Login failed. Server error: " + response.message()
                    );

                } catch (Exception e) {
                    loginBtn.setEnabled(true);
                    passwordLayout.setError(
                            "Response parse error: " + e.getMessage()
                    );
                    Log.e(
                            ACT_TAG,
                            "Exception parsing login response",
                            e
                    );
                }
            }

            @Override
            public void onFailure(
                    Call<LoginResponse> call,
                    Throwable t
            ) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }

                loginBtn.setEnabled(true);

                String message = t == null || t.getMessage() == null
                        ? "Unable to connect to server."
                        : t.getMessage();

                Log.e(ACT_TAG, "Network error during login: " + message, t);

                passwordLayout.setError(
                        "Network error. Please check internet/server connection."
                );
            }
        });
    }

    private void handleSuccessfulLogin(LoginResponse loginResponse, String username, String password) {
        if (loginResponse == null) return;

        if (!loginResponse.isSuccess()) {
            passwordLayout.setError(
                    loginResponse.getMessage() != null
                            ? loginResponse.getMessage()
                            : "Login failed"
            );
            return;
        }

        // Save authentication token.
        String token = loginResponse.getToken();
        if (token != null && !token.isEmpty()) {
            ApiClient.setToken(LoginActivity.this, token);
        }

        /*
         * A successful login also proves that the saved license key was
         * accepted by the backend. This is especially important when a
         * previously verified license was restored locally and the startup
         * device check was intentionally skipped.
         *
         * Re-registering the FCM token is safe because the backend updates
         * the existing row for this device_id.
         */
        registerFcmAfterVerifiedLicense("login_success");

        // Remember me
        if (rememberMe.isChecked()) {
            prefs.edit()
                    .putBoolean(KEY_REMEMBER, true)
                    .putString(KEY_SAVED_USER, username)
                    .putString(KEY_SAVED_PASS, password)
                    .apply();
        } else {
            prefs.edit()
                    .remove(KEY_REMEMBER)
                    .remove(KEY_SAVED_USER)
                    .remove(KEY_SAVED_PASS)
                    .apply();
        }

        // Save permissions
        PrefHelper.savePermissions(
                LoginActivity.this,
                loginResponse.getData() != null
                        && loginResponse.getData().getPermissions() != null
                        ? loginResponse.getData().getPermissions()
                        : new HashMap<>()
        );

        // Save backend printer configuration returned by the successful login API.
        // PrefHelper keeps the previous valid configuration when this list is empty.
        cachePrintersFromOnlineLogin(loginResponse);

        // Sync RFID power now
        try {
            syncRfidPowerAfterLogin();
        } catch (Exception e) {
            Log.w(ACT_TAG, "syncRfidPowerAfterLogin failed: " + e.getMessage());
        }

        // Update header info and navigate
        try {
            if (loginResponse.getData() != null) {
                LoginResponse.LoginData.User user = loginResponse.getData().getUser();

                String userName = user != null && user.getName() != null
                        ? user.getName()
                        : "";

                List<String> wsList = user != null ? user.getWorkingStages() : null;

                String wsText = (wsList == null || wsList.isEmpty())
                        ? "-"
                        : TextUtils.join(", ", wsList);

                PrefHelper.saveHeaderUser(LoginActivity.this, userName, wsText);
            }

            NavigationView nav = findViewById(R.id.nav_view);
            if (nav != null) {
                View header = nav.getHeaderView(0);
                if (header != null) {
                    TextView tvUser = header.findViewById(R.id.tvUserName);
                    if (tvUser != null) {
                        String savedUserName = PrefHelper.getHeaderUserName(LoginActivity.this);
                        String savedStage = PrefHelper.getHeaderWorkingStage(LoginActivity.this);
                        String combined = savedUserName + "\n" + savedStage;
                        tvUser.setText(combined);
                    }
                }
            }
        } catch (Exception ignored) {
        }

        Snackbar.make(findViewById(android.R.id.content), "Login successful!", Snackbar.LENGTH_SHORT).show();
        startActivity(new Intent(LoginActivity.this, DashboardActivity.class));
        finish();
    }

    /**
     * Stores printers received during a successful online login.
     *
     * Priority after this method:
     * 1. Current non-empty login API printer list
     * 2. Previously cached API printer list
     * 3. PrinterManager hardcoded fallback
     */
    private void cachePrintersFromOnlineLogin(LoginResponse loginResponse) {
        if (loginResponse == null || loginResponse.getPrinters().isEmpty()) {
            int cachedCount = PrefHelper.getSavedPrinters(LoginActivity.this).size();

            if (cachedCount > 0) {
                Log.w(
                        ACT_TAG,
                        "Login returned no printers; keeping " + cachedCount + " cached printer(s)"
                );
            } else {
                Log.w(
                        ACT_TAG,
                        "Login returned no printers and no cache exists; hardcoded fallback will be used"
                );
            }
            return;
        }

        boolean saved = PrefHelper.savePrinters(
                LoginActivity.this,
                loginResponse.getPrinters()
        );

        if (saved) {
            Log.i(
                    ACT_TAG,
                    "Printer configuration updated from login API: "
                            + loginResponse.getPrinters().size()
                            + " printer(s)"
            );
        } else {
            Log.w(ACT_TAG, "No valid API printers were saved; previous cache remains unchanged");
        }
    }

    /**
     * Restores printer configuration while logging in without internet.
     * Existing dedicated cache always wins. The printers inside the saved login
     * response are used as a migration/fallback for users saved by an older app.
     */
    /**
     * Try to ensure device power matches saved preference.
     * Best-effort and will not block login.
     */
    private void syncRfidPowerAfterLogin() {
        if (mDevice == null) return;

        try {
            try {
                mDevice.close();
            } catch (Exception ignored) {
            }

            if (!mDevice.open()) {
                Log.w(ACT_TAG, "syncRfidPowerAfterLogin: failed to open device");
                return;
            }

            int savedPower = PrefHelper.getRfidPower(this);
            int devicePower = mDevice.getPower();

            Log.d(ACT_TAG, "PowerCheck - device:" + devicePower + " saved:" + savedPower);

            if (devicePower != savedPower) {
                boolean setOk = false;

                try {
                    setOk = mDevice.setPower(savedPower);
                } catch (Throwable t) {
                    try {
                        java.lang.reflect.Method m =
                                mDevice.getClass().getMethod("setPower", int.class);
                        m.invoke(mDevice, savedPower);
                        setOk = true;
                    } catch (Exception ex) {
                        Log.w(ACT_TAG, "reflection setPower failed: " + ex.getMessage());
                    }
                }

                int newPower = mDevice.getPower();

                if (setOk && newPower == savedPower) {
                    PrefHelper.saveRfidPower(this, savedPower);
                    Log.i(ACT_TAG, "RFID power synced to " + savedPower);
                } else {
                    PrefHelper.saveRfidPower(this, newPower);
                    Log.w(ACT_TAG, "Could not apply saved power - persisted actual:" + newPower);
                }
            } else {
                PrefHelper.saveRfidPower(this, devicePower);
            }

        } catch (Exception e) {
            Log.w(ACT_TAG, "syncRfidPowerAfterLogin exception: " + e.getMessage());
        } finally {
            try {
                mDevice.close();
            } catch (Exception ignored) {
            }
        }
    }

    // ---------------------------------------------------------------------
    // License dialog & server helpers
    // ---------------------------------------------------------------------

    private void showLicenseDialog(boolean hideCreateButton, String prefillLicense) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Enter License Key");

        View dialogView = getLayoutInflater().inflate(R.layout.dialog_license, null);
        final TextInputEditText licenseInput =
                dialogView.findViewById(R.id.licenseInput);
        final ProgressBar progressBar =
                dialogView.findViewById(R.id.progressBar);
        final Button createBtn =
                dialogView.findViewById(R.id.createLicenseBtn);

        progressBar.setVisibility(View.GONE);
        if (!TextUtils.isEmpty(prefillLicense)) {
            licenseInput.setText(prefillLicense);
            licenseInput.post(() -> {
                try {
                    int len = licenseInput.getText() != null
                            ? licenseInput.getText().length()
                            : 0;

                    if (len > 0) {
                        licenseInput.setSelection(0, len);
                    }
                } catch (Exception ignored) {
                }
            });
        } else {
            licenseInput.setText("");
        }

        if (createBtn != null) {
            createBtn.setVisibility(
                    hideCreateButton ? View.GONE : View.VISIBLE
            );
        }

        builder.setView(dialogView)
                .setCancelable(false)
                .setPositiveButton("Verify", null)
                .setNegativeButton("Exit", (d, which) -> {
                    d.dismiss();
                    finish();
                });

        final AlertDialog dialog = builder.create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();

        Button positive =
                dialog.getButton(AlertDialog.BUTTON_POSITIVE);

        positive.setOnClickListener(v -> {
            String license = licenseInput.getText() == null
                    ? ""
                    : licenseInput.getText().toString().trim();

            if (TextUtils.isEmpty(license)) {
                licenseInput.setError("License required");
                return;
            }

            positive.setEnabled(false);
            progressBar.setVisibility(View.VISIBLE);

            String androidId = getAndroidId(this);

            verifyLicenseWithServer(
                    androidId,
                    license,
                    (ok, message, data) -> runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        positive.setEnabled(true);
                        progressBar.setVisibility(View.GONE);

                        if (ok) {
                            String endDate =
                                    data != null && data.endDate != null
                                            ? data.endDate
                                            : "";

                            String licenseKey =
                                    data != null && data.licenseKey != null
                                            ? data.licenseKey
                                            : license;

                            setLicenseVerifiedLocal(
                                    licenseKey,
                                    endDate
                            );

                            if (loginBtn != null) {
                                loginBtn.setEnabled(true);
                            }

                            /*
                             * Manual license verification succeeded and the
                             * backend has bound/confirmed this device. Only now
                             * do we register the FCM token.
                             */
                            registerFcmAfterVerifiedLicense(
                                    "license_verify_success"
                            );

                            Snackbar.make(
                                    findViewById(android.R.id.content),
                                    "License verified",
                                    Snackbar.LENGTH_SHORT
                            ).show();

                            dialog.dismiss();

                        } else {
                            markLicenseUnverified();

                            licenseInput.setError(
                                    message != null
                                            ? message
                                            : "Verification failed"
                            );
                        }
                    })
            );
        });

        if (createBtn != null) {
            createBtn.setOnClickListener(v -> {
                createBtn.setEnabled(false);
                progressBar.setVisibility(View.VISIBLE);

                String androidId = getAndroidId(this);

                java.text.SimpleDateFormat fmt =
                        new java.text.SimpleDateFormat(
                                "yyyy-MM-dd",
                                java.util.Locale.getDefault()
                        );

                java.util.Calendar cal =
                        java.util.Calendar.getInstance();

                cal.add(java.util.Calendar.YEAR, 1);

                String endDate = fmt.format(cal.getTime());

                createLicenseWithServer(
                        androidId,
                        endDate,
                        (ok, message, data) -> runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            createBtn.setEnabled(true);
                            progressBar.setVisibility(View.GONE);

                            if (ok) {
                                String createdKey =
                                        data != null
                                                ? data.licenseKey
                                                : null;

                                String text =
                                        createdKey != null
                                                ? "\nLicense: " + createdKey
                                                : "";

                                new AlertDialog.Builder(LoginActivity.this)
                                        .setTitle("License Created")
                                        .setMessage(text)
                                        .setPositiveButton(
                                                "Copy Key",
                                                (dd, ww) -> {
                                                    if (createdKey != null) {
                                                        android.content.ClipboardManager clipboard =
                                                                (android.content.ClipboardManager)
                                                                        getSystemService(CLIPBOARD_SERVICE);

                                                        android.content.ClipData clip =
                                                                android.content.ClipData.newPlainText(
                                                                        "license",
                                                                        createdKey
                                                                );

                                                        clipboard.setPrimaryClip(clip);

                                                        Snackbar.make(
                                                                findViewById(android.R.id.content),
                                                                "License copied to clipboard",
                                                                Snackbar.LENGTH_SHORT
                                                        ).show();
                                                    }
                                                }
                                        )
                                        .setNegativeButton("OK", null)
                                        .show();

                            } else {
                                Snackbar.make(
                                        findViewById(android.R.id.content),
                                        message != null
                                                ? message
                                                : "Failed to create license",
                                        Snackbar.LENGTH_LONG
                                ).show();
                            }
                        })
                );
            });
        }
    }

    private interface LicenseCallback {
        void onResult(boolean ok, String message, LicenseResponse.LicenseData data);
    }

    private interface CheckDeviceCallback {
        void onResult(boolean ok, String message, LicenseResponse.LicenseData data);
    }

    private void verifyLicenseWithServer(String deviceId, String licenseKey, LicenseCallback callback) {
        ApiService apiService = ApiClient.getPublicClient().create(ApiService.class);
        LicenseRequest req = new LicenseRequest(deviceId, licenseKey, BuildConfig.VERSION_CODE);

        apiService.verifyLicense(req).enqueue(new Callback<LicenseResponse>() {
            @Override
            public void onResponse(Call<LicenseResponse> call, Response<LicenseResponse> response) {
                try {
                    if (response.isSuccessful() && response.body() != null) {
                        LicenseResponse res = response.body();
                        callback.onResult(res.isSuccess(), res.getMessage(), res.getData());
                        return;
                    }

                    if (response.errorBody() != null) {
                        String raw = response.errorBody().string();

                        try {
                            LicenseResponse lr = new Gson().fromJson(raw, LicenseResponse.class);
                            if (lr != null) {
                                callback.onResult(lr.isSuccess(), lr.getMessage(), lr.getData());
                                return;
                            }
                        } catch (Exception ignored) {
                        }

                        try {
                            JSONObject jo = new JSONObject(raw);
                            if (jo.has("message")) {
                                callback.onResult(false, jo.getString("message"), null);
                                return;
                            }
                        } catch (Exception ignored) {
                        }

                        callback.onResult(false, raw, null);
                        return;
                    }

                    callback.onResult(false, "Server error: " + response.message(), null);

                } catch (Exception e) {
                    callback.onResult(false, "Error parsing server response", null);
                }
            }

            @Override
            public void onFailure(Call<LicenseResponse> call, Throwable t) {
                callback.onResult(false, "Network error: " + t.getMessage(), null);
            }
        });
    }

    private void createLicenseWithServer(String deviceId, String endDate, LicenseCallback callback) {
        ApiService apiService = ApiClient.getPublicClient().create(ApiService.class);

        CreateLicenseRequest req =
                new CreateLicenseRequest(deviceId, endDate, "INACTIVE", BuildConfig.VERSION_CODE);

        apiService.createLicense(req).enqueue(new Callback<LicenseResponse>() {
            @Override
            public void onResponse(Call<LicenseResponse> call, Response<LicenseResponse> response) {
                try {
                    if (response.isSuccessful() && response.body() != null) {
                        LicenseResponse res = response.body();
                        callback.onResult(res.isSuccess(), res.getMessage(), res.getData());
                        return;
                    }

                    if (response.errorBody() != null) {
                        String raw = response.errorBody().string();

                        try {
                            LicenseResponse lr = new Gson().fromJson(raw, LicenseResponse.class);
                            if (lr != null) {
                                callback.onResult(lr.isSuccess(), lr.getMessage(), lr.getData());
                                return;
                            }
                        } catch (Exception ignored) {
                        }

                        try {
                            JSONObject jo = new JSONObject(raw);
                            if (jo.has("message")) {
                                callback.onResult(false, jo.getString("message"), null);
                                return;
                            }
                        } catch (Exception ignored) {
                        }

                        callback.onResult(false, raw, null);
                        return;
                    }

                    callback.onResult(false, "Server error: " + response.message(), null);

                } catch (Exception e) {
                    callback.onResult(false, "Error parsing server response", null);
                }
            }

            @Override
            public void onFailure(Call<LicenseResponse> call, Throwable t) {
                callback.onResult(false, "Network error: " + t.getMessage(), null);
            }
        });
    }

    private void checkDeviceWithServer(String deviceId, CheckDeviceCallback callback) {
        ApiService apiService = ApiClient.getPublicClient().create(ApiService.class);

        DeviceCheckRequest req =
                new DeviceCheckRequest(deviceId, BuildConfig.VERSION_CODE);

        apiService.checkDevice(req).enqueue(new Callback<LicenseResponse>() {
            @Override
            public void onResponse(Call<LicenseResponse> call, Response<LicenseResponse> response) {
                try {
                    if (response.isSuccessful() && response.body() != null) {
                        LicenseResponse res = response.body();

                        LicenseResponse.LicenseData data = res.getData();
                        if (data == null) data = new LicenseResponse.LicenseData();

                        if ((data.status == null || data.status.isEmpty())
                                && res.getStatus() != null) {
                            data.status = res.getStatus();
                        }

                        callback.onResult(res.isSuccess(), res.getMessage(), data);
                        return;
                    }

                    if (response.errorBody() != null) {
                        String raw = response.errorBody().string();

                        try {
                            LicenseResponse lr = new Gson().fromJson(raw, LicenseResponse.class);
                            if (lr != null) {
                                LicenseResponse.LicenseData data = lr.getData();
                                if (data == null) data = new LicenseResponse.LicenseData();

                                if ((data.status == null || data.status.isEmpty())
                                        && lr.getStatus() != null) {
                                    data.status = lr.getStatus();
                                }

                                callback.onResult(lr.isSuccess(), lr.getMessage(), data);
                                return;
                            }
                        } catch (Exception ignored) {
                        }

                        callback.onResult(false, "No license found", null);
                        return;
                    }

                    callback.onResult(false, "Server error: " + response.message(), null);

                } catch (Exception e) {
                    callback.onResult(false, "Error parsing server response", null);
                }
            }

            @Override
            public void onFailure(Call<LicenseResponse> call, Throwable t) {
                callback.onResult(false, "Network error: " + t.getMessage(), null);
            }
        });
    }

    // ---------------------------------------------------------------------
    // Utility
    // ---------------------------------------------------------------------

    public static String getAndroidId(android.content.Context ctx) {
        try {
            String id = Settings.Secure.getString(
                    ctx.getContentResolver(),
                    Settings.Secure.ANDROID_ID
            );
            return id != null ? id : "";
        } catch (Exception e) {
            Log.w(ACT_TAG, "Couldn't read ANDROID_ID: " + e.getMessage());
            return "";
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (mDevice != null) {
            try {
                mDevice.open();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();

        if (mDevice != null) {
            try {
                mDevice.close();
            } catch (Exception ignored) {
            }
        }
    }
}