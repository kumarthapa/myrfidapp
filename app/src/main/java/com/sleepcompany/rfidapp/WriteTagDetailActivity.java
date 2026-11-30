package com.sleepcompany.rfidapp;

import android.content.Context;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textview.MaterialTextView;
import com.seuic.uhf.EPC;
import com.seuic.uhf.UHFService;
import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ApiService;
import com.sleepcompany.rfidapp.network.BondingProductsRequest;
import com.sleepcompany.rfidapp.network.BondingResponse;
import com.sleepcompany.rfidapp.util.SnackbarHelper;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Reads one RFID tag and appends a validated suffix to the product QA code.
 * The update is sent directly to the backend API; backend validation is authoritative.
 */
public class WriteTagDetailActivity extends BaseDrawerActivity {

    public static final String EXTRA_PRODUCT_ID = "extra_product_id";
    public static final String EXTRA_QA_CODE = "extra_qa_code";
    public static final String EXTRA_PRODUCT_NAME = "extra_product_name";
    public static final String EXTRA_PRODUCT_MODEL = "extra_product_model";
    public static final String RESULT_FINAL_QA = "result_final_qa";

    private static final String TAG = "WriteTagDetail";
    private static final int SCAN_TIMEOUT_MS = 3_000;
    private static final int[] HARDWARE_KEYS = {
            142,
            KeyEvent.KEYCODE_F1,
            KeyEvent.KEYCODE_F2
    };

    /**
     * Two to five uppercase alphanumeric characters.
     * The first character must be a digit from 0 to 9.
     */
    private static final Pattern INPUT_PATTERN =
            Pattern.compile("^[0-9][A-Z0-9]{1,4}$");

    private MaterialTextView tvTitleQaCode;
    private MaterialTextView tvTitleName;
    private MaterialTextView tvTitleModel;
    private MaterialTextView tvValidation;
    private MaterialTextView tvScannedTag;
    private MaterialTextView tvScanStatus;
    private TextInputEditText etExtraDetails;
    private MaterialButton btnScan;
    private MaterialButton btnWrite;

    private UHFService uhfDevice;

    private final AtomicBoolean isScanning = new AtomicBoolean(false);
    private final ExecutorService scanExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private Future<?> scanFuture;
    private Call<BondingResponse> updateQaCall;
    private Runnable scanTimeoutRunnable;
    private Runnable finishRunnable;

    private String scannedTagId;
    private String initialQaCode;

    private volatile boolean hasFirstTag = false;
    private boolean alertShown = false;
    private boolean isSubmitting = false;
    private boolean activityDestroyed = false;

    @Override
    protected int getLayoutResourceId() {
        return R.layout.activity_write_tag_detail;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // BaseDrawerActivity already called setContentView(). Calling it again
        // here would replace the Activity content view.
        setupToolbar();
        bindViews();
        readIntentData();
        initializeUiState();
        initializeUhfDevice();
        setupListeners();
    }

    private void setupToolbar() {
        MaterialToolbar pageToolbar = findViewById(R.id.toolbar);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
            getSupportActionBar().setTitle("Read / Update QA");
        }

        if (pageToolbar != null) {
            pageToolbar.setNavigationOnClickListener(view -> handleBackNavigation());
        }
    }

    private void bindViews() {
        btnScan = findViewById(R.id.btnScan);
        tvTitleQaCode = findViewById(R.id.tvTitleQaCode);
        tvTitleName = findViewById(R.id.tvTitleName);
        tvTitleModel = findViewById(R.id.tvTitleModel);
        etExtraDetails = findViewById(R.id.etExtraDetails);
        tvValidation = findViewById(R.id.tvValidation);
        tvScannedTag = findViewById(R.id.tvScannedTag);
        tvScanStatus = findViewById(R.id.tvScanStatus);
        btnWrite = findViewById(R.id.btnWrite);
    }

    private void readIntentData() {
        Intent intent = getIntent();

        initialQaCode = safe(intent.getStringExtra(EXTRA_QA_CODE));
        String productName = safe(intent.getStringExtra(EXTRA_PRODUCT_NAME));
        String productModel = safe(intent.getStringExtra(EXTRA_PRODUCT_MODEL));

        tvTitleQaCode.setText(initialQaCode.isEmpty() ? "-" : initialQaCode);
        tvTitleName.setText(productName.isEmpty() ? "-" : productName);
        tvTitleModel.setText(productModel.isEmpty() ? "-" : productModel);
    }

    private void initializeUiState() {
        tvScannedTag.setText("-");
        tvScanStatus.setVisibility(View.GONE);

        etExtraDetails.setFocusable(false);
        etExtraDetails.setFocusableInTouchMode(false);
        etExtraDetails.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5)});

        btnScan.requestFocus();

        String initialValue = etExtraDetails.getText() == null
                ? ""
                : etExtraDetails.getText().toString().trim();

        validateInputAndUpdateUi(initialValue);
        updateWriteButtonState(initialValue);
    }

    private void initializeUhfDevice() {
        try {
            uhfDevice = UHFService.getInstance();

            if (uhfDevice == null) {
                throw new IllegalStateException("UHF hardware is unavailable.");
            }

            Log.d(TAG, "UHF device initialized.");
        } catch (Exception e) {
            uhfDevice = null;
            Toast.makeText(
                    this,
                    "This device does not support UHF RFID scanning.",
                    Toast.LENGTH_LONG
            ).show();
            Log.w(TAG, "UHF service is unavailable.", e);
        }
    }

    private void setupListeners() {
        etExtraDetails.setOnTouchListener((view, event) -> {
            if (isEmpty(scannedTagId)) {
                showScanRequiredDialog("Please scan a tag before entering details.");
                return true;
            }

            etExtraDetails.setFocusable(true);
            etExtraDetails.setFocusableInTouchMode(true);
            etExtraDetails.requestFocus();
            showKeyboard();
            return false;
        });

        etExtraDetails.setOnFocusChangeListener((view, hasFocus) -> {
            if (!hasFocus) {
                hideKeyboard();
                etExtraDetails.post(() -> {
                    etExtraDetails.setFocusable(false);
                    etExtraDetails.setFocusableInTouchMode(false);
                });
            }
        });

        etExtraDetails.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence text,
                    int start,
                    int count,
                    int after
            ) {
                // No action required.
            }

            @Override
            public void onTextChanged(
                    CharSequence text,
                    int start,
                    int before,
                    int count
            ) {
                // No action required.
            }

            @Override
            public void afterTextChanged(Editable editable) {
                String original = editable == null ? "" : editable.toString();
                String transformed = transformLettersToUpper(original);

                if (transformed.length() > 5) {
                    transformed = transformed.substring(0, 5);
                }

                if (!original.equals(transformed)) {
                    int selection = etExtraDetails.getSelectionStart();

                    etExtraDetails.removeTextChangedListener(this);
                    etExtraDetails.setText(transformed);
                    etExtraDetails.setSelection(
                            Math.min(transformed.length(), Math.max(0, selection))
                    );
                    etExtraDetails.addTextChangedListener(this);
                }

                String cleanValue = transformed.trim();
                validateInputAndUpdateUi(cleanValue);
                updateWriteButtonState(cleanValue);
            }
        });

        btnScan.setOnClickListener(view -> toggleScan());

        btnWrite.setOnClickListener(view -> {
            if (isSubmitting) {
                return;
            }

            String extraCode = etExtraDetails.getText() == null
                    ? ""
                    : etExtraDetails.getText()
                    .toString()
                    .trim()
                    .toUpperCase(Locale.ROOT);

            if (!isValidInput(extraCode)) {
                Toast.makeText(
                        this,
                        "Invalid extra details.",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            if (isEmpty(scannedTagId)) {
                showScanRequiredDialog(
                        "Please scan a tag before updating the QA code."
                );
                return;
            }

            int productId = getIntent().getIntExtra(EXTRA_PRODUCT_ID, 0);
            if (productId <= 0) {
                showError("Product ID is missing.");
                return;
            }

            String finalQa = initialQaCode + extraCode;
            showConfirmDialogAndUpdate(
                    productId,
                    scannedTagId,
                    finalQa,
                    extraCode
            );
        });
    }

    private void toggleScan() {
        if (etExtraDetails.hasFocus()) {
            etExtraDetails.clearFocus();
        }

        if (isScanning.get()) {
            stopRfidScan();
        } else {
            startRfidScan();
        }
    }

    private void showScanRequiredDialog(String message) {
        if (alertShown || activityDestroyed) {
            return;
        }

        alertShown = true;
        new AlertDialog.Builder(this)
                .setTitle("Scan Required")
                .setMessage(message)
                .setPositiveButton("OK", (dialog, which) -> alertShown = false)
                .setOnCancelListener(dialog -> alertShown = false)
                .setCancelable(false)
                .show();
    }

    private void showKeyboard() {
        InputMethodManager inputMethodManager =
                (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);

        if (inputMethodManager != null) {
            inputMethodManager.showSoftInput(
                    etExtraDetails,
                    InputMethodManager.SHOW_IMPLICIT
            );
        }
    }

    private void hideKeyboard() {
        InputMethodManager inputMethodManager =
                (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);

        if (inputMethodManager != null) {
            inputMethodManager.hideSoftInputFromWindow(
                    etExtraDetails.getWindowToken(),
                    0
            );
        }
    }

    private String transformLettersToUpper(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }

        StringBuilder transformed = new StringBuilder(input.length());
        for (int index = 0; index < input.length(); index++) {
            char character = input.charAt(index);
            transformed.append(Character.isLetter(character)
                    ? Character.toUpperCase(character)
                    : character);
        }

        return transformed.toString();
    }

    private void validateInputAndUpdateUi(String value) {
        String input = value == null ? "" : value;

        if (input.isEmpty()) {
            showValidation("Enter 2 to 5 characters. First must be digit 0-9.");
        } else if (input.length() < 2) {
            showValidation("Minimum 2 characters required.");
        } else if (input.length() > 5) {
            showValidation("Maximum 5 characters allowed.");
        } else if (!isValidInput(input)) {
            showValidation(
                    "First character must be 0-9. Use only letters and digits."
            );
        } else {
            tvValidation.setText("");
            tvValidation.setVisibility(View.GONE);
        }
    }

    private void showValidation(String message) {
        tvValidation.setText(message);
        tvValidation.setVisibility(View.VISIBLE);
    }

    private boolean isValidInput(String value) {
        if (value == null) {
            return false;
        }

        String input = value.trim().toUpperCase(Locale.ROOT);
        return input.length() >= 2
                && input.length() <= 5
                && INPUT_PATTERN.matcher(input).matches();
    }

    private void updateWriteButtonState() {
        String currentInput = etExtraDetails.getText() == null
                ? ""
                : etExtraDetails.getText().toString();
        updateWriteButtonState(currentInput);
    }

    private void updateWriteButtonState(String currentInput) {
        boolean shouldEnable = isValidInput(currentInput)
                && !isEmpty(scannedTagId)
                && !isScanning.get()
                && !isSubmitting;

        btnWrite.setEnabled(shouldEnable);
    }

    private void startRfidScan() {
        if (uhfDevice == null) {
            Toast.makeText(
                    this,
                    "UHF device is unavailable.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (isSubmitting || isScanning.get()) {
            return;
        }

        removeScanTimeout();
        hasFirstTag = false;

        if (etExtraDetails.hasFocus()) {
            etExtraDetails.clearFocus();
        }

        etExtraDetails.setFocusable(false);
        etExtraDetails.setFocusableInTouchMode(false);

        isScanning.set(true);
        updateScanUi(true);
        updateWriteButtonState();

        scanTimeoutRunnable = () -> {
            if (isScanning.get()) {
                stopRfidScan();
                tvScanStatus.setText("Scan timeout (3 seconds)");
                tvScanStatus.setVisibility(View.VISIBLE);
            }
        };
        mainHandler.postDelayed(scanTimeoutRunnable, SCAN_TIMEOUT_MS);

        scanFuture = scanExecutor.submit(() -> {
            EPC epc = new EPC();

            while (isScanning.get() && !Thread.currentThread().isInterrupted()) {
                try {
                    if (uhfDevice != null && uhfDevice.inventoryOnce(epc, 300)) {
                        String tagId = epc.getId();

                        if (!isEmpty(tagId) && !hasFirstTag) {
                            hasFirstTag = true;
                            String cleanTagId = tagId.trim();

                            runOnUiThread(() -> handleScannedTag(cleanTagId));
                            break;
                        }
                    }
                } catch (Exception e) {
                    Log.e(TAG, "RFID inventory failed.", e);
                    break;
                }

                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }

            runOnUiThread(() -> {
                if (!activityDestroyed) {
                    updateScanUi(false);
                }
            });
        });
    }

    private void handleScannedTag(String tagId) {
        if (activityDestroyed || isEmpty(tagId)) {
            return;
        }

        scannedTagId = tagId;
        tvScannedTag.setText(scannedTagId);
        tvScanStatus.setText(
                "Tag scanned. Enter extra details to create the QA code."
        );
        tvScanStatus.setVisibility(View.VISIBLE);

        playScanSuccessSound();
        stopRfidScan();
    }

    private void playScanSuccessSound() {
        try {
            MediaPlayer mediaPlayer = MediaPlayer.create(this, R.raw.scan);

            if (mediaPlayer != null) {
                mediaPlayer.setOnCompletionListener(MediaPlayer::release);
                mediaPlayer.start();
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to play scan sound.", e);
        }
    }

    private void stopRfidScan() {
        isScanning.set(false);
        removeScanTimeout();

        if (scanFuture != null && !scanFuture.isDone()) {
            scanFuture.cancel(true);
        }
        scanFuture = null;

        if (!activityDestroyed) {
            updateScanUi(false);
            updateWriteButtonState();
        }
    }

    private void removeScanTimeout() {
        if (scanTimeoutRunnable != null) {
            mainHandler.removeCallbacks(scanTimeoutRunnable);
            scanTimeoutRunnable = null;
        }
    }

    private void updateScanUi(boolean scanning) {
        if (scanning) {
            btnScan.setText("Stop Scan");
            tvScanStatus.setText("Scanning...");
            tvScanStatus.setVisibility(View.VISIBLE);
            btnWrite.setEnabled(false);
            return;
        }

        btnScan.setText("Start Scan");

        if (isEmpty(scannedTagId)) {
            tvScanStatus.setVisibility(View.GONE);
            tvScannedTag.setText("-");
        }
    }

    private void showConfirmDialogAndUpdate(
            int productId,
            String tagId,
            String finalQa,
            String extraCode
    ) {
        String message = "Final QA: " + finalQa
                + "\n\nUpdate this for tag " + tagId + "?";

        new AlertDialog.Builder(this)
                .setTitle("Confirm Update")
                .setMessage(message)
                .setPositiveButton(
                        "Update",
                        (dialog, which) -> updateQaCode(
                                productId,
                                tagId,
                                finalQa,
                                extraCode
                        )
                )
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateQaCode(
            int productId,
            String tagId,
            String finalQa,
            String extraCode
    ) {
        if (isSubmitting) {
            return;
        }

        isSubmitting = true;
        setSubmissionUi(true, "Updating server...");

        BondingProductsRequest request = new BondingProductsRequest();
        request.setProductId(productId);
        request.setQaCode(finalQa);
        request.setRfidTag(tagId);
        request.setLastCode(extraCode);

        ApiService apiService = ApiClient
                .getClient(getApplicationContext())
                .create(ApiService.class);

        updateQaCall = apiService.updateQaCode(request);
        updateQaCall.enqueue(new Callback<BondingResponse>() {
            @Override
            public void onResponse(
                    @NonNull Call<BondingResponse> call,
                    @NonNull Response<BondingResponse> response
            ) {
                if (call != updateQaCall) {
                    return;
                }
                updateQaCall = null;

                if (!canUpdateUi()) {
                    return;
                }

                BondingResponse body = response.body();

                if (response.isSuccessful()
                        && body != null
                        && body.isSuccess()) {
                    handleQaCodeSuccess(finalQa);
                    return;
                }

                // Only a confirmed backend success completes the update.
                // Any HTTP/backend error remains an error in the online-only app.
                String errorMessage = extractApiError(response, body);
                resetSubmissionUi();
                showError(errorMessage);
            }

            @Override
            public void onFailure(
                    @NonNull Call<BondingResponse> call,
                    @NonNull Throwable throwable
            ) {
                if (call != updateQaCall) {
                    return;
                }
                updateQaCall = null;

                if (call.isCanceled() || !canUpdateUi()) {
                    return;
                }

                Log.e(TAG, "QA update failed.", throwable);
                resetSubmissionUi();
                showError("Unable to reach server. Please check your internet connection and try again.");
            }
        });
    }

    private String extractApiError(
            Response<BondingResponse> response,
            BondingResponse body
    ) {
        if (body != null && !isEmpty(body.getMessage())) {
            return body.getMessage().trim();
        }

        try {
            if (response.errorBody() != null) {
                String errorJson = response.errorBody().string();
                JSONObject object = new JSONObject(errorJson);

                if (object.has("message")) {
                    return object.getString("message");
                }

                if (object.has("errors")) {
                    JSONObject errors = object.getJSONObject("errors");
                    Iterator<String> keys = errors.keys();

                    if (keys.hasNext()) {
                        String key = keys.next();
                        return errors.getJSONArray(key).getString(0);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to parse QA update error.", e);
        }

        return "Failed to update QA code. HTTP " + response.code();
    }

    private void handleQaCodeSuccess(String finalQa) {
        if (!canUpdateUi()) {
            return;
        }

        tvScanStatus.setVisibility(View.GONE);

        SnackbarHelper.showTopCenter(
                this,
                "QA code updated successfully.",
                true
        );

        completeQaUpdate(finalQa, 1_000L);
    }

    private void completeQaUpdate(String finalQa, long delayMs) {

        if (finishRunnable != null) {
            mainHandler.removeCallbacks(finishRunnable);
        }

        finishRunnable = () -> {

            if (!activityDestroyed && !isFinishing()) {

                Intent intent = new Intent(
                        WriteTagDetailActivity.this,
                        ScannerActivity.class
                );

                intent.addFlags(
                        Intent.FLAG_ACTIVITY_CLEAR_TOP |
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                );

                startActivity(intent);
                finish();
            }
        };

        mainHandler.postDelayed(finishRunnable, delayMs);
    }

    private void setSubmissionUi(boolean submitting, String statusMessage) {
        isSubmitting = submitting;
        btnScan.setEnabled(!submitting);
        btnWrite.setEnabled(false);
        tvScanStatus.setVisibility(View.VISIBLE);
        tvScanStatus.setText(statusMessage);
    }

    private void resetSubmissionUi() {
        isSubmitting = false;
        btnScan.setEnabled(true);
        tvScanStatus.setVisibility(View.GONE);
        updateWriteButtonState();
    }

    private void showError(String message) {
        SnackbarHelper.showTopCenter(
                this,
                message == null || message.trim().isEmpty()
                        ? "An error occurred."
                        : message.trim(),
                false
        );
    }

    private boolean canUpdateUi() {
        return !activityDestroyed && !isFinishing() && !isDestroyed();
    }

    private static String safe(String value) {
        return value != null ? value.trim() : "";
    }

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private void handleBackNavigation() {
        if (isSubmitting) {
            Toast.makeText(
                    this,
                    "Please wait while the QA update is being saved.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        finish();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        for (int hardwareKey : HARDWARE_KEYS) {
            if (keyCode == hardwareKey) {
                if (event != null && event.getRepeatCount() > 0) {
                    return true;
                }

                if (!isSubmitting) {
                    toggleScan();
                }
                return true;
            }
        }

        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            handleBackNavigation();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onBackPressed() {
        handleBackNavigation();
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (uhfDevice != null && !uhfDevice.open()) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onPause() {
        stopRfidScan();

        if (uhfDevice != null) {
            uhfDevice.close();
        }

        super.onPause();
    }

    @Override
    protected void onDestroy() {
        activityDestroyed = true;

        removeScanTimeout();

        if (finishRunnable != null) {
            mainHandler.removeCallbacks(finishRunnable);
            finishRunnable = null;
        }

        if (updateQaCall != null) {
            updateQaCall.cancel();
            updateQaCall = null;
        }

        isScanning.set(false);
        if (scanFuture != null && !scanFuture.isDone()) {
            scanFuture.cancel(true);
        }
        scanFuture = null;

        scanExecutor.shutdownNow();
        try {
            if (!scanExecutor.awaitTermination(500, TimeUnit.MILLISECONDS)) {
                Log.w(TAG, "Scan executor did not terminate in time.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}