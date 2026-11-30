package com.sleepcompany.rfidapp;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import android.widget.AutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textview.MaterialTextView;
import com.seuic.uhf.EPC;
import com.seuic.uhf.UHFService;
import com.sleepcompany.rfidapp.databinding.ActivityScannerBinding;
import com.sleepcompany.rfidapp.model.Product;
import com.sleepcompany.rfidapp.model.StagesStatusRequest;
import com.sleepcompany.rfidapp.model.UpdateProductDetailsRequest;
import com.sleepcompany.rfidapp.model.UpdateStageRequest;
import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ApiService;
import com.sleepcompany.rfidapp.network.StagesStatusResponse;
import com.sleepcompany.rfidapp.network.TagResponse;
import com.sleepcompany.rfidapp.util.LastCodeValidator;
import com.sleepcompany.rfidapp.util.PrefHelper;
import com.sleepcompany.rfidapp.util.PrinterManager;
import com.sleepcompany.rfidapp.util.SnackbarHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
/**
 * ScannerActivity - RFID scanning, product lookup, stage/status updates,
 * reject/rework flow, product editing and label printing.
 *
 * All product and stage operations are handled directly by the backend API.
 * The backend remains the authoritative source for validation and state.
 */
public class ScannerActivity extends AppCompatActivity {

    private ActivityScannerBinding binding;
    private UHFService mDevice;

    private MaterialButton updateStageBtn, rejectBtn;
    private CircularProgressIndicator scanProgress;
    private MaterialTextView scanStatusText;
    private LinearLayout emptyScanState;

    private MaterialTextView qaCode;
    private MaterialTextView scannedProduct;
    private MaterialTextView scannedProductSKU;

    // Actual Foam Size display + inline editor
    private MaterialTextView scannedActualFoamSize;
    private ImageButton ivEditActualFoamSize;
    private com.google.android.material.textfield.TextInputLayout actualFoamSizeEditLayout;
    private TextInputEditText etActualFoamSizeEdit;
    private LinearLayout actualFoamSizeEditButtons;
    private MaterialButton btnSaveActualFoamSize, btnCancelActualFoamSizeEdit;

    private AutoCompleteTextView scannedStage, scannedQcStatus;
    private MaterialTextView scannedSize;
    private MaterialTextView scannedStatus;
    private MaterialCardView scanResultCard;

    private MaterialCardView failedResultCard;
    private MaterialTextView failedQaCode, failedProduct, failedSize, failedStage, failedQcStatus, failedRemarks;
    private LinearLayout llFailedDefectsContainer;
    private ImageButton ivFailedCardPrint, ivFailedCardClear;

    private TextInputEditText etRemarks;
    private LinearLayout llDefectsContainer;
    private MaterialCardView defectsCard;
    private ImageButton ivCardClear;
    private ImageButton ivCardPrint;

    private boolean isScanning = false;
    private Thread scanThread;

    private Product selectedProduct;
    private String lastScannedTagId;
    private Button ivFailedCardRework;

    private Map<String, String> lastStagesMap = null;
    private Map<String, String> lastStatusMap = null;
    private Map<String, List<Map<String, String>>> lastDefectsMap = new HashMap<>();

    private static final int[] HARDWARE_KEYS = {142, KeyEvent.KEYCODE_F1, KeyEvent.KEYCODE_F2};
    private static final String PERMISSION_QA_CODE_EDIT = "qa_code.edit";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private BluetoothAdapter btAdapter;

    private final static int REQUEST_BT_ENABLE = 0;
    private final static int REQUEST_BT_ADDR = 1;
    private boolean mBtOpenSilent = true;

    private PrinterManager printerManager;

    private ImageButton ivEditProduct;
    private AlertDialog productEditDialog;

    private final Object printLock = new Object();
    private volatile boolean isPrintDialogShown = false;

    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private List<String> lastAllowedStageKeys = new ArrayList<>();

    // Prevent duplicate write submissions while an API request is in progress.
    private volatile boolean isStageUpdateInProgress = false;
    private volatile boolean isProductDetailsUpdateInProgress = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityScannerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupToolbar();
        initializeViews();
        setupDropdowns();
        setupClickListeners();

        try {
            mDevice = UHFService.getInstance();
            if (mDevice == null) {
                throw new Exception("UHF hardware not available on this device");
            }
            initializeRFIDPower();
        } catch (Exception e) {
            mDevice = null;
            Toast.makeText(this,
                    "This device does not support UHF RFID scanning.",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        printerManager = new PrinterManager(this, this, new PrinterManager.PrinterCallback() {
            @Override
            public void onPrinterConnected(@NonNull String deviceInfo) {
                Toast.makeText(ScannerActivity.this, "Printer connected: " + deviceInfo, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onPrinterDisconnected() {
                Toast.makeText(ScannerActivity.this, "Printer disconnected", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onPrintSuccess() {
                Toast.makeText(ScannerActivity.this, "Print succeeded", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onPrintError(@NonNull String error) {
                Toast.makeText(ScannerActivity.this, "Print error: " + error, Toast.LENGTH_LONG).show();
            }
        });

        openBuletooth();
        autoConnectSavedPrinterIfNeeded();
    }

    private void autoConnectSavedPrinterIfNeeded() {
        final String savedMac = PrefHelper.getPrinterMac(this);
        if (savedMac == null || savedMac.isEmpty()) {
            Log.d("PRINTER", "No saved printer mac to auto-connect.");
            return;
        }

        if (printerManager != null && printerManager.isConnected()) {
            Log.d("PRINTER", "Already connected to printer: " + printerManager.getDeviceInfo());
            return;
        }

        btAdapter = BluetoothAdapter.getDefaultAdapter();
        if (btAdapter == null) {
            Log.d("PRINTER", "No Bluetooth hardware available; cannot auto connect.");
            return;
        }

        if (!btAdapter.isEnabled()) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                boolean enabled = btAdapter.enable();
                Log.d("PRINTER", "Requested Bluetooth enable: " + enabled);
                mainHandler.postDelayed(this::connectToSavedPrinterBackground, 800);
                return;
            } else {
                Toast.makeText(this, "Enable Bluetooth to connect saved printer", Toast.LENGTH_SHORT).show();
                return;
            }
        }

        connectToSavedPrinterBackground();
    }

    private void initializeRFIDPower() {
        if (mDevice == null) return;
        int savedPower = PrefHelper.getRfidPower(this);
        try {
            Method m = mDevice.getClass().getMethod("setPower", int.class);
            m.invoke(mDevice, savedPower);
            Log.d("RFID_POWER", "RFID Power applied: " + savedPower + " dBm");
        } catch (Exception e) {
            Log.w("RFID_POWER", "Failed to apply saved power: " + e.getMessage());
        }
    }

    private void connectToSavedPrinterBackground() {
        if (printerManager == null) return;
        bgExecutor.execute(() -> {
            Log.d("PRINTER", "Auto connecting to saved printer...");
            try {
                printerManager.connectBluetooth();
            } catch (Exception e) {
                Log.e("PRINTER", "Auto connect exception: " + e.getMessage(), e);
                mainHandler.post(() -> Toast.makeText(ScannerActivity.this, "Auto connect failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void openBuletooth() {
        btAdapter = BluetoothAdapter.getDefaultAdapter();
        Log.d("Bluetooth", "btAdapter: " + btAdapter);
        if (btAdapter == null) {
            Toast.makeText(this, "No Found Bluetooth Hardware", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if (!btAdapter.isEnabled()) {
            Toast.makeText(this, "Bluetooth Openint", Toast.LENGTH_SHORT).show();
            if (!mBtOpenSilent) {
                Intent mIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
                startActivityForResult(mIntent, REQUEST_BT_ENABLE);
            } else {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                    return;
                }
                btAdapter.enable();
                Toast.makeText(this, "Bluetooth Open", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "Bluetooth Open", Toast.LENGTH_SHORT).show();
        }
    }

    private BroadcastReceiver dynamicReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent.getAction().equals("cp31.printerstatus")) {
                String msg = intent.getStringExtra("msg");
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
            }
        }
    };

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @SuppressLint("WrongConstant")
        @Override
        public void onReceive(android.content.Context context, Intent intent) {
            String action = intent.getAction();
            if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
                Toast.makeText(context, "Bluetooth Disconnect", Toast.LENGTH_SHORT).show();
            }
        }
    };

    private void setupToolbar() {
        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeAsUpIndicator(R.drawable.ic_arrow_back);
            getSupportActionBar().setTitle("Scan RFID Tag");
        }
        binding.toolbar.setNavigationOnClickListener(v -> onBackPressed());
    }

    @Override
    public boolean onOptionsItemSelected(android.view.MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void initializeViews() {
        updateStageBtn = binding.updateStageBtn;
        rejectBtn = binding.rejectBtn;

        scanProgress = binding.scanProgress;
        scanStatusText = binding.scanStatusText;
        emptyScanState = binding.emptyScanState;

        qaCode = binding.qaCode;
        scannedProduct = binding.scannedProduct;
        scannedProductSKU = binding.scannedProductSKU;
        scannedActualFoamSize = binding.scannedActualFoamSize;

        scannedStage = binding.scannedStage;
        scannedQcStatus = binding.scannedQcStatus;

        scannedSize = binding.scannedSize;
        scannedStatus = binding.scannedStatus;
        scanResultCard = binding.scanResultCard;

        failedResultCard = binding.failedResultCard;
        failedQaCode = binding.failedQaCode;
        failedProduct = binding.failedProduct;
        failedSize = binding.failedSize;
        failedStage = binding.failedStage;
        failedQcStatus = binding.failedQcStatus;
        failedRemarks = binding.failedRemarks;
        llFailedDefectsContainer = binding.llFailedDefectsContainer;
        ivFailedCardPrint = binding.ivFailedCardPrint;
        ivFailedCardClear = binding.ivFailedCardClear;

        ivFailedCardRework = binding.ivFailedCardRework;
        ivFailedCardRework.setVisibility(View.GONE);

        etRemarks = binding.etRemarks;
        llDefectsContainer = binding.llDefectsContainer;
        defectsCard = binding.defectsCard;
        ivCardClear = binding.ivCardClear;
        ivCardPrint = binding.ivCardPrint;
        ivFailedCardClear = binding.ivFailedCardClear;

        scannedStage.setInputType(InputType.TYPE_NULL);
        scannedQcStatus.setInputType(InputType.TYPE_NULL);

        updateStageBtn.setEnabled(false);
        rejectBtn.setEnabled(false);

        ivCardPrint.setVisibility(View.GONE);
        ivCardClear.setVisibility(View.GONE);
        ivFailedCardClear.setVisibility(View.GONE);
        defectsCard.setVisibility(View.GONE);

        ivEditProduct = binding.ivEditProduct;
        if (ivEditProduct != null) {
            // The editor is shown only after a product is loaded and its
            // stage and permission rules have been applied.
            ivEditProduct.setVisibility(View.GONE);
        }

        ivEditActualFoamSize = binding.ivEditActualFoamSize;
        actualFoamSizeEditLayout = binding.actualFoamSizeEditLayout;
        etActualFoamSizeEdit = binding.etActualFoamSizeEdit;
        actualFoamSizeEditButtons = binding.actualFoamSizeEditButtons;
        btnSaveActualFoamSize = binding.btnSaveActualFoamSize;
        btnCancelActualFoamSizeEdit = binding.btnCancelActualFoamSizeEdit;


        if (failedResultCard != null) failedResultCard.setVisibility(View.GONE);
        if (ivFailedCardPrint != null) ivFailedCardPrint.setVisibility(View.GONE);

        if (actualFoamSizeEditLayout != null) actualFoamSizeEditLayout.setVisibility(View.GONE);
        if (actualFoamSizeEditButtons != null) actualFoamSizeEditButtons.setVisibility(View.GONE);

        scannedStage.setOnItemClickListener((parent, view, position, id) -> {
            evaluateUpdateButtonState();
            handleQcStageSelection();
        });
        scannedQcStatus.setOnItemClickListener((parent, view, position, id) -> {
            evaluateUpdateButtonState();
            handleQcStageSelection();
        });

        if (ivFailedCardPrint != null) {
            ivFailedCardPrint.setOnClickListener(v -> {
                if (printerManager != null && printerManager.isConnected()) {
                    showConfirmPrintDialog(selectedProduct);
                } else {
                    Toast.makeText(ScannerActivity.this, "Printer not connected", Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (ivFailedCardClear != null) {
            ivFailedCardClear.setOnClickListener(v -> clearUI());
        }
    }

    private void setupDropdowns() {
        fetchStagesAndStatuses(null, null, null);
    }

    private void setupClickListeners() {
        updateStageBtn.setOnClickListener(v -> onUpdateClicked());

        setupProductEditorListeners();

        if (ivFailedCardRework != null) {
            ivFailedCardRework.setOnClickListener(v -> onReworkClicked());
        }

        rejectBtn.setOnClickListener(v -> onRejectClicked());

        ivCardClear.setOnClickListener(v -> clearUI());
        ivFailedCardClear.setOnClickListener(v -> clearUI());

        ivCardPrint.setOnClickListener(v -> {
            if (printerManager != null && printerManager.isConnected()) {
                showConfirmPrintDialog(selectedProduct);
            } else {
                Log.d("PRINTER", "Printer not connected");
                Toast.makeText(this, "Printer not connected", Toast.LENGTH_SHORT).show();
            }
        });

        scannedStage.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP && !isFinishing() && !isDestroyed()) {
                scannedStage.post(() -> {
                    if (!isFinishing() && !isDestroyed()) scannedStage.showDropDown();
                });
            }
            return false;
        });

        scannedQcStatus.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP && !isFinishing() && !isDestroyed()) {
                scannedQcStatus.post(() -> {
                    if (!isFinishing() && !isDestroyed()) scannedQcStatus.showDropDown();
                });
            }
            return false;
        });
    }

    private void setupProductEditorListeners() {
        // --------------------------------------------------
        // PRODUCT DETAILS POPUP
        // Product Name + SKU + Size + optional QA edit description.
        // --------------------------------------------------
        if (ivEditProduct != null) {
            ivEditProduct.setOnClickListener(v -> openProductDetailsEditor());
        }

        // --------------------------------------------------
        // ACTUAL FOAM SIZE EDITOR - EXISTING FEATURE
        // --------------------------------------------------
        if (ivEditActualFoamSize != null) {
            ivEditActualFoamSize.setOnClickListener(v -> {
                String current = scannedActualFoamSize == null || scannedActualFoamSize.getText() == null
                        ? ""
                        : scannedActualFoamSize.getText().toString().trim();

                etActualFoamSizeEdit.setText(current.equals("-") ? "" : current);
                actualFoamSizeEditLayout.setError(null);
                actualFoamSizeEditLayout.setVisibility(View.VISIBLE);
                actualFoamSizeEditButtons.setVisibility(View.VISIBLE);
                etActualFoamSizeEdit.requestFocus();
                showKeyboard(etActualFoamSizeEdit);

            });
        }

        if (btnCancelActualFoamSizeEdit != null) {
            btnCancelActualFoamSizeEdit.setOnClickListener(v -> {
                if (actualFoamSizeEditLayout != null) {
                    actualFoamSizeEditLayout.setVisibility(View.GONE);
                    actualFoamSizeEditLayout.setError(null);
                }

                if (actualFoamSizeEditButtons != null) {
                    actualFoamSizeEditButtons.setVisibility(View.GONE);
                }

                if (etActualFoamSizeEdit != null) {
                    etActualFoamSizeEdit.setText("");
                }

                hideKeyboard(etActualFoamSizeEdit);

                if (btnSaveActualFoamSize != null) {
                    btnSaveActualFoamSize.setEnabled(true);
                }
            });
        }

        if (btnSaveActualFoamSize != null) {
            btnSaveActualFoamSize.setOnClickListener(v -> {
                String newActualFoamSize = etActualFoamSizeEdit.getText() == null
                        ? ""
                        : etActualFoamSizeEdit.getText().toString().trim();

                if (newActualFoamSize.isEmpty()) {
                    actualFoamSizeEditLayout.setError("Actual foam size cannot be empty");
                    etActualFoamSizeEdit.requestFocus();
                    return;
                }

                String current = scannedActualFoamSize == null || scannedActualFoamSize.getText() == null
                        ? ""
                        : scannedActualFoamSize.getText().toString().trim();

                if ("-".equals(current)) {
                    current = "";
                }

                if (newActualFoamSize.equals(current)) {
                    if (actualFoamSizeEditLayout != null) actualFoamSizeEditLayout.setVisibility(View.GONE);
                    if (actualFoamSizeEditButtons != null) actualFoamSizeEditButtons.setVisibility(View.GONE);
                    hideKeyboard(etActualFoamSizeEdit);
                    return;
                }

                btnSaveActualFoamSize.setEnabled(false);
                actualFoamSizeEditLayout.setError(null);

                saveProductFields(
                        lastScannedTagId,
                        null,
                        null,
                        null,
                        null,
                        newActualFoamSize,
                        null,
                        () -> {
                        },
                        errorMsg -> runOnUiThread(() -> {
                            btnSaveActualFoamSize.setEnabled(true);
                            actualFoamSizeEditLayout.setError(errorMsg);
                        })
                );
            });

            if (etActualFoamSizeEdit != null) {
                etActualFoamSizeEdit.setOnEditorActionListener((v, actionId, event) -> {
                    if (btnSaveActualFoamSize != null) btnSaveActualFoamSize.performClick();
                    return true;
                });
            }
        }
    }

    private void openProductDetailsEditor() {

        if (!hasQaCodeEditPermission()) {
            hideProductEditor();
            SnackbarHelper.showTopCenter(
                    ScannerActivity.this,
                    "You don't have permission to edit QA details",
                    false
            );
            return;
        }

        if (selectedProduct == null) {
            SnackbarHelper.showTopCenter(
                    ScannerActivity.this,
                    "No product loaded",
                    false
            );
            return;
        }

        if (isProductDetailsUpdateInProgress) {
            SnackbarHelper.showTopCenter(
                    ScannerActivity.this,
                    "Please wait for the current update to finish",
                    false
            );
            return;
        }

        // Prevent multiple edit dialogs from opening.
        if (productEditDialog != null && productEditDialog.isShowing()) {
            return;
        }

        // Inflate our new popup layout.
        View dialogView = getLayoutInflater().inflate(
                R.layout.dialog_edit_product,
                null
        );

        // --------------------------------------------------
        // Popup views
        // --------------------------------------------------

        com.google.android.material.textfield.TextInputLayout popupProductLayout =
                dialogView.findViewById(R.id.productEditLayout);

        com.google.android.material.textfield.TextInputLayout popupSkuLayout =
                dialogView.findViewById(R.id.productSkuEditLayout);

        com.google.android.material.textfield.TextInputLayout popupSizeLayout =
                dialogView.findViewById(R.id.productSizeEditLayout);

        com.google.android.material.textfield.TextInputLayout popupLastCodeLayout =
                dialogView.findViewById(R.id.lastCodeEditLayout);

        com.google.android.material.textfield.TextInputLayout popupRemarksLayout =
                dialogView.findViewById(R.id.productDetailsRemarksLayout);


        TextInputEditText popupProductName =
                dialogView.findViewById(R.id.etProductNameEdit);

        TextInputEditText popupSku =
                dialogView.findViewById(R.id.etProductSkuEdit);

        TextInputEditText popupSize =
                dialogView.findViewById(R.id.etProductSizeEdit);

        TextInputEditText popupLastCode =
                dialogView.findViewById(R.id.etLastCodeEdit);

        TextInputEditText popupRemarks =
                dialogView.findViewById(R.id.etProductDetailsRemarksEdit);


        MaterialButton popupCancelButton =
                dialogView.findViewById(R.id.btnCancelProductEdit);

        MaterialButton popupSaveButton =
                dialogView.findViewById(R.id.btnSaveProduct);


        // --------------------------------------------------
        // Current product values
        // --------------------------------------------------

        String currentName =
                valueOrEmpty(selectedProduct.getProductName());

        String currentSku =
                valueOrEmpty(selectedProduct.getSku());

        String currentSize =
                valueOrEmpty(selectedProduct.getSize());

        String currentLastCode =
                valueOrEmpty(selectedProduct.getLastCode());


        popupProductName.setText(currentName);
        popupSku.setText(currentSku);
        popupSize.setText(currentSize);
        popupLastCode.setText(currentLastCode);
        popupRemarks.setText("");

        // Same Last Code input rules used in ReprocessActivity.
        popupLastCode.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(5)
        });

        popupLastCode.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s == null) return;

                String upper = s.toString().toUpperCase();

                if (!upper.equals(s.toString())) {
                    int position = popupLastCode.getSelectionStart();

                    popupLastCode.removeTextChangedListener(this);
                    popupLastCode.setText(upper);
                    popupLastCode.setSelection(
                            Math.min(upper.length(), Math.max(position, 0))
                    );
                    popupLastCode.addTextChangedListener(this);
                }
            }
        });


        // --------------------------------------------------
        // Create dialog
        // --------------------------------------------------

        productEditDialog =
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                        ScannerActivity.this
                )
                        .setView(dialogView)
                        .setCancelable(true)
                        .create();


        // --------------------------------------------------
        // Cancel
        // --------------------------------------------------

        popupCancelButton.setOnClickListener(v -> {

            hideKeyboard(dialogView);

            if (productEditDialog != null) {
                productEditDialog.dismiss();
            }
        });


        // --------------------------------------------------
        // Save
        // --------------------------------------------------

        popupSaveButton.setOnClickListener(v -> {

            // Clear previous validation errors.
            popupProductLayout.setError(null);
            popupSkuLayout.setError(null);
            popupSizeLayout.setError(null);
            popupLastCodeLayout.setError(null);
            popupRemarksLayout.setError(null);


            String newName =
                    popupProductName.getText() == null
                            ? ""
                            : popupProductName.getText()
                            .toString()
                            .trim();


            String newSku =
                    popupSku.getText() == null
                            ? ""
                            : popupSku.getText()
                            .toString()
                            .trim();


            String newSize =
                    popupSize.getText() == null
                            ? ""
                            : popupSize.getText()
                            .toString()
                            .trim();


            String rawLastCode =
                    popupLastCode.getText() == null
                            ? ""
                            : popupLastCode.getText()
                            .toString()
                            .trim();

            String newLastCode =
                    LastCodeValidator.normalize(rawLastCode);


            String qaEditDescription =
                    popupRemarks.getText() == null
                            ? ""
                            : popupRemarks.getText()
                            .toString()
                            .trim();


            // --------------------------------------------------
            // Validation
            // --------------------------------------------------

            if (newName.isEmpty()) {

                popupProductLayout.setError(
                        "Product name cannot be empty"
                );

                popupProductName.requestFocus();
                return;
            }


            if (newSku.isEmpty()) {

                popupSkuLayout.setError(
                        "SKU cannot be empty"
                );

                popupSku.requestFocus();
                return;
            }


            if (newSize.isEmpty()) {

                popupSizeLayout.setError(
                        "Size cannot be empty"
                );

                popupSize.requestFocus();
                return;
            }

            String lastCodeError =
                    LastCodeValidator.getError(newLastCode);

            if (lastCodeError != null) {

                popupLastCodeLayout.setError(lastCodeError);
                popupLastCode.requestFocus();
                return;
            }


            // --------------------------------------------------
            // Detect actual changes
            // --------------------------------------------------

            boolean nameChanged =
                    !newName.equals(currentName);

            boolean skuChanged =
                    !newSku.equals(currentSku);

            boolean sizeChanged =
                    !newSize.equals(currentSize);

            boolean lastCodeChanged =
                    !newLastCode.equals(
                            LastCodeValidator.normalize(currentLastCode)
                    );


            if (!nameChanged
                    && !skuChanged
                    && !sizeChanged
                    && !lastCodeChanged) {

                SnackbarHelper.showTopCenter(
                        ScannerActivity.this,
                        "No product detail changes found",
                        true
                );

                return;
            }


            // Prevent double tap.
            popupSaveButton.setEnabled(false);


            // --------------------------------------------------
            // Existing API method
            // --------------------------------------------------

            saveProductFields(
                    lastScannedTagId,
                    newName,
                    newSku,
                    newSize,
                    newLastCode,

                    // Actual Foam Size remains separate.
                    null,

                    qaEditDescription,

                    // SUCCESS
                    () -> {

                        hideKeyboard(dialogView);

                        if (productEditDialog != null
                                && productEditDialog.isShowing()) {

                            productEditDialog.dismiss();
                        }

                        productEditDialog = null;
                    },

                    // ERROR
                    errorMsg -> runOnUiThread(() -> {

                        popupSaveButton.setEnabled(true);

                        popupProductLayout.setError(
                                errorMsg
                        );
                    })
            );
        });


        // --------------------------------------------------
        // Keyboard Next actions
        // --------------------------------------------------

        popupProductName.setOnEditorActionListener(
                (v, actionId, event) -> {

                    popupSku.requestFocus();
                    showKeyboard(popupSku);

                    return true;
                }
        );


        popupSku.setOnEditorActionListener(
                (v, actionId, event) -> {

                    popupSize.requestFocus();
                    showKeyboard(popupSize);

                    return true;
                }
        );


        popupSize.setOnEditorActionListener(
                (v, actionId, event) -> {

                    popupLastCode.requestFocus();
                    showKeyboard(popupLastCode);

                    return true;
                }
        );


        popupLastCode.setOnEditorActionListener(
                (v, actionId, event) -> {

                    popupRemarks.requestFocus();
                    showKeyboard(popupRemarks);

                    return true;
                }
        );


        popupRemarks.setOnEditorActionListener(
                (v, actionId, event) -> {

                    popupSaveButton.performClick();

                    return true;
                }
        );


        // --------------------------------------------------
        // Dialog cleanup
        // --------------------------------------------------

        productEditDialog.setOnDismissListener(dialog -> {

            hideKeyboard(dialogView);

            productEditDialog = null;
        });


        // Show popup.
        productEditDialog.show();


        // Focus Product Name.
        popupProductName.postDelayed(() -> {

            popupProductName.requestFocus();

            popupProductName.setSelection(
                    popupProductName.length()
            );

        }, 200);
    }





    private String valueOrEmpty(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    private void startRFIDScan() {
        if (isStageUpdateInProgress || isProductDetailsUpdateInProgress) {
            Toast.makeText(this, "Please wait for the current update to finish", Toast.LENGTH_SHORT).show();
            return;
        }

        if (mDevice == null) {
            Toast.makeText(this, "UHF device not available", Toast.LENGTH_SHORT).show();
            return;
        }

        syncRfidPowerBeforeScan();
        isScanning = true;
        updateScanUI(true);

        scanThread = new Thread(() -> {
            while (isScanning) {
                try {
                    EPC epc = new EPC();
                    if (mDevice != null && mDevice.inventoryOnce(epc, 150)) {
                        String tagId = epc.getId();
                        if (tagId != null && !tagId.isEmpty()) {
                            runOnUiThread(() -> {
                                stopRFIDScan();
                                lastScannedTagId = tagId;
                                Log.d("RFID_SCAN", "Scanned Tag ID: " + tagId);
                                playScanSuccessSound();
                                checkProductWithAPI(tagId);
                            });
                            break;
                        }
                    }
                } catch (Exception e) {
                    Log.e("RFID_SCAN", "inventory exception", e);
                    break;
                }

                try {
                    Thread.sleep(100);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        });

        scanThread.start();

        mainHandler.postDelayed(() -> {
            if (isScanning) {
                Log.d("RFID_SCAN", "Auto-stop: Timeout reached");
                stopRFIDScan();
                Toast.makeText(ScannerActivity.this, "Scan timeout (4 seconds)", Toast.LENGTH_SHORT).show();
            }
        }, 4000);
    }

    private void playScanSuccessSound() {
        try {
            MediaPlayer mediaPlayer = MediaPlayer.create(this, R.raw.scan);
            if (mediaPlayer != null) {
                mediaPlayer.setOnCompletionListener(MediaPlayer::release);
                mediaPlayer.start();
            }
        } catch (Exception e) {
            Log.e("RFID_SCAN", "Error playing sound: " + e.getMessage());
        }
    }

    private void showEmptyScanState() {
        if (emptyScanState != null) {
            emptyScanState.setVisibility(View.VISIBLE);
        }
    }

    private void hideEmptyScanState() {
        if (emptyScanState != null) {
            emptyScanState.setVisibility(View.GONE);
        }
    }

    private void stopRFIDScan() {
        isScanning = false;
        if (scanThread != null) scanThread.interrupt();
        updateScanUI(false);
    }

    private void updateScanUI(boolean scanning) {
        if (scanning) {
            hideEmptyScanState();

            scanProgress.setVisibility(View.VISIBLE);
            scanStatusText.setText("Scanning...");
            scanStatusText.setVisibility(View.VISIBLE);

            scanResultCard.setVisibility(View.GONE);
            if (failedResultCard != null) failedResultCard.setVisibility(View.GONE);

            ivCardPrint.setVisibility(View.GONE);
            ivCardClear.setVisibility(View.GONE);

            if (ivFailedCardPrint != null) ivFailedCardPrint.setVisibility(View.GONE);
            if (ivFailedCardClear != null) ivFailedCardClear.setVisibility(View.GONE);
        } else {
            scanProgress.setVisibility(View.GONE);
            scanStatusText.setVisibility(View.GONE);

            if (selectedProduct == null
                    && (lastScannedTagId == null || lastScannedTagId.trim().isEmpty())) {
                showEmptyScanState();
            }
        }
    }

    private void checkProductWithAPI(String tagId) {
        hideEmptyScanState();

        scanStatusText.setText("Checking product...");
        scanStatusText.setVisibility(View.VISIBLE);

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);

        apiService.getProductDetailsByTagId(tagId).enqueue(new Callback<TagResponse>() {
            @Override
            public void onResponse(Call<TagResponse> call, Response<TagResponse> response) {
                if (isFinishing() || isDestroyed()) return;

                scanStatusText.setVisibility(View.GONE);

                if (response.isSuccessful()
                        && response.body() != null
                        && response.body().isSuccess()
                        && response.body().getProduct() != null) {

                    selectedProduct = response.body().getProduct();
                    lastScannedTagId = tagId;

                    showLoadedProduct(tagId, selectedProduct);
                    return;
                }

                showNoProductFound(tagId);
            }

            @Override
            public void onFailure(Call<TagResponse> call, Throwable t) {
                if (isFinishing() || isDestroyed()) return;

                scanStatusText.setVisibility(View.GONE);
                selectedProduct = null;

                Log.e("API_ERROR", "Failed to fetch product from backend.", t);

                SnackbarHelper.showTopCenter(
                        ScannerActivity.this,
                        "Unable to reach server. Please check the internet connection and try again.",
                        false
                );
            }
        });
    }


    private void showLoadedProduct(String tagId, Product product) {
        if (product == null) {
            showNoProductFound(tagId);
            return;
        }

        String latestStatus = product.getLatestStatus();
        latestStatus = latestStatus == null ? "" : latestStatus.trim();

        if ("FAIL".equalsIgnoreCase(latestStatus)) {
            displayFailedProductDetails(tagId, product);
        } else {
            displayProductDetails(tagId, product);
            new Handler(Looper.getMainLooper())
                    .postDelayed(this::autoConnectSavedPrinterIfNeeded, 800);
        }
    }


    private void displayProductDetails(String tagId, Product product) {
        if (product == null) return;

        hideEmptyScanState();

        if (failedResultCard != null) failedResultCard.setVisibility(View.GONE);

        if (qaCode != null) qaCode.setText(product.getQAcode());
        if (scannedProduct != null) scannedProduct.setText(product.getProductName());
        if (scannedProductSKU != null) scannedProductSKU.setText(product.getSku());
        if (scannedActualFoamSize != null) {
            String actualFoamSize = product.getActualFoamSize();
            scannedActualFoamSize.setText(
                    actualFoamSize == null || actualFoamSize.trim().isEmpty()
                            ? "-"
                            : actualFoamSize
            );
        }
        if (scannedSize != null) scannedSize.setText(product.getSize() == null ? "-" : product.getSize());
        if (scannedStatus != null) scannedStatus.setText(product.getLatestStatus() == null ? "-" : product.getLatestStatus());

        applyLockingByStage(
                product.getLatestStage(),
                product.getLatestStatus()
        );
        updateProductEditIconsVisibility(product.getLatestStage());

        String qc_status = product.getLatestStatus() == null ? "PENDING" : product.getLatestStatus();
        String remarks = product.getLatestRemarks() == null ? "" : product.getLatestRemarks();

        if (etRemarks != null) {
            etRemarks.setText(remarks);
            etRemarks.setEnabled(
                    !isStageLocked(
                            product.getLatestStage(),
                            product.getLatestStatus()
                    )
            );
        }

        fetchStagesAndStatuses(product.getLatestStage(), qc_status, remarks);

        if (scanResultCard != null) scanResultCard.setVisibility(View.VISIBLE);
        if (ivCardPrint != null) ivCardPrint.setVisibility(View.VISIBLE);
        if (ivCardClear != null) ivCardClear.setVisibility(View.VISIBLE);

        if (updateStageBtn != null) {
            updateStageBtn.setVisibility(View.VISIBLE);
            updateStageBtn.setEnabled(
                    !isStageLocked(
                            product.getLatestStage(),
                            product.getLatestStatus()
                    )
                            && scannedStage.getText() != null
                            && scannedStage.getText().toString().trim().length() > 0
            );
        }

        if (rejectBtn != null) {
            rejectBtn.setVisibility(View.VISIBLE);
            rejectBtn.setEnabled(
                    !isStageLocked(
                            product.getLatestStage(),
                            product.getLatestStatus()
                    )
            );
        }

        scannedStage.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP && !isFinishing() && !isDestroyed()) {
                scannedStage.post(() -> {
                    if (!isFinishing() && !isDestroyed()) scannedStage.showDropDown();
                });
            }
            return false;
        });

        scannedQcStatus.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP && !isFinishing() && !isDestroyed()) {
                scannedQcStatus.post(() -> {
                    if (!isFinishing() && !isDestroyed()) scannedQcStatus.showDropDown();
                });
            }
            return false;
        });

        // A returned mattress restarts here, but only through Bonding QC / PASS.
        if (isCurrentProductReturnState()) {
            applyReturnRestartState();
        }
    }

    private void displayFailedProductDetails(String tagId, Product product) {
        if (product == null) return;

        hideEmptyScanState();

        selectedProduct = product;
        lastScannedTagId = tagId;

        if (scanResultCard != null) scanResultCard.setVisibility(View.GONE);
        if (failedResultCard != null) failedResultCard.setVisibility(View.VISIBLE);

        if (ivFailedCardPrint != null) {
            ivFailedCardPrint.setVisibility(printerManager != null && printerManager.isConnected() ? View.VISIBLE : View.GONE);
        }

        if (ivFailedCardClear != null) ivFailedCardClear.setVisibility(View.VISIBLE);

        if (ivFailedCardRework != null) {
            boolean reworkAllowed = isReworkEligibleProduct(product);
            ivFailedCardRework.setVisibility(reworkAllowed ? View.VISIBLE : View.GONE);
            ivFailedCardRework.setEnabled(reworkAllowed);
        }

        populateFailedCard(product);

        if (ivFailedCardPrint != null) {
            ivFailedCardPrint.setVisibility(printerManager != null && printerManager.isConnected() ? View.VISIBLE : View.GONE);
        }

        if (ivFailedCardClear != null) ivFailedCardClear.setVisibility(View.VISIBLE);

        String qc_status = product.getLatestStatus() == null ? "PENDING" : product.getLatestStatus();
        fetchStagesAndStatuses(product.getLatestStage(), qc_status, product.getLatestRemarks());
    }

    private void populateFailedCard(Product product) {
        if (product == null) return;

        if (failedQaCode != null) failedQaCode.setText(product.getQAcode() == null ? "-" : product.getQAcode());
        if (failedProduct != null) failedProduct.setText(product.getProductName() == null ? "-" : product.getProductName());
        if (failedSize != null) failedSize.setText(product.getSize() == null ? "-" : product.getSize());

        String displayStage = product.getLatestStage();
        if (product.getLatestStage() != null && lastStagesMap != null) {
            String mapped = getValueForKey(lastStagesMap, product.getLatestStage());
            if (mapped != null) displayStage = mapped;
        }

        if (failedStage != null) failedStage.setText(displayStage == null ? "-" : displayStage);

        String displayQc = product.getLatestStatus();
        if (product.getLatestStatus() != null && lastStatusMap != null) {
            String mapped = getValueForKey(lastStatusMap, product.getLatestStatus());
            if (mapped != null) displayQc = mapped;
        }

        if (failedQcStatus != null) failedQcStatus.setText(displayQc == null ? "-" : displayQc);
        if (failedRemarks != null) failedRemarks.setText(product.getLatestRemarks() == null ? "-" : product.getLatestRemarks());

        populateFailedDefects(product.getLatestStage(), product.getLatestDefectsPoints());
    }

    private void populateFailedDefects(String stageKey, List<String> defectKeys) {
        if (llFailedDefectsContainer == null) return;
        llFailedDefectsContainer.removeAllViews();

        List<String> names = new ArrayList<>();

        if (defectKeys != null && !defectKeys.isEmpty()) {
            for (String dKey : defectKeys) {
                String foundName = null;

                if (stageKey != null && lastDefectsMap.containsKey(stageKey)) {
                    List<Map<String, String>> defs = lastDefectsMap.get(stageKey);
                    if (defs != null) {
                        for (Map<String, String> m : defs) {
                            String value = m.get("value");
                            String name = m.get("name");
                            if (value != null && value.equalsIgnoreCase(dKey)) {
                                foundName = name;
                                break;
                            }
                        }
                    }
                }

                names.add(foundName != null ? foundName : dKey);
            }
        } else {
            if (stageKey != null && lastDefectsMap.containsKey(stageKey)) {
                List<Map<String, String>> defs = lastDefectsMap.get(stageKey);
                if (defs != null) {
                    for (Map<String, String> m : defs) {
                        String name = m.get("name");
                        if (name != null) names.add(name);
                    }
                }
            }
        }

        if (names.isEmpty()) {
            MaterialTextView tv = new MaterialTextView(this);
            tv.setText("No defect points recorded for this product.");
            tv.setPadding(0, dpToPx(4), 0, dpToPx(4));
            llFailedDefectsContainer.addView(tv);
            return;
        }

        for (String n : names) {
            MaterialTextView tv = new MaterialTextView(this);
            tv.setText(" " + n);
            tv.setTextSize(14);
            tv.setPadding(0, dpToPx(4), 0, dpToPx(4));
            llFailedDefectsContainer.addView(tv);
        }
    }

    private void applyLockingByStage(String stage, String status) {
        boolean locked = isStageLocked(stage, status);

        if (scannedStage != null) {
            scannedStage.setEnabled(!locked);
        }

        if (scannedQcStatus != null) {
            scannedQcStatus.setEnabled(!locked);
        }

        if (etRemarks != null) {
            etRemarks.setEnabled(!locked);
        }

        // Reject/FAIL must never be possible once Packaging has PASSed
        // (or after downstream final states).
        if (locked && rejectBtn != null) {
            rejectBtn.setEnabled(false);
        }

        if (locked) {
            if (scannedStage != null) {
                scannedStage.setHint("Locked after Packaging PASS");
            }

            if (scannedQcStatus != null) {
                scannedQcStatus.setHint("Locked");
            }
        } else {
            if (scannedStage != null) {
                scannedStage.setHint("");
            }

            if (scannedQcStatus != null) {
                scannedQcStatus.setHint("");
            }
        }
    }

    private boolean isStageLocked(String stage, String status) {
        if (stage == null) return false;

        String stageKey = stage.trim().toLowerCase();
        String statusKey = status == null
                ? ""
                : status.trim().toUpperCase();

        // Final downstream states always stay locked.
        if ("ready for shipment".equals(stageKey)
                || "shipped".equals(stageKey)) {
            return true;
        }

        // Packaging becomes final only after PASS.
        if ("packaging".equals(stageKey)) {
            return "PASS".equals(statusKey);
        }

        return false;
    }

    private void handleQcStageSelection() {
        if (selectedProduct == null) {
            if (defectsCard != null) defectsCard.setVisibility(View.GONE);
            if (llDefectsContainer != null) llDefectsContainer.removeAllViews();
            if (rejectBtn != null) rejectBtn.setEnabled(false);
            evaluateUpdateButtonState();
            return;
        }

        String selectedStageDisplay = scannedStage.getText() == null
                ? ""
                : scannedStage.getText().toString().trim();

        String selectedQcDisplay = scannedQcStatus.getText() == null
                ? ""
                : scannedQcStatus.getText().toString().trim();

        String stageKey = getKeyForValue(lastStagesMap, selectedStageDisplay);
        if (stageKey == null) stageKey = selectedStageDisplay;

        String qcKey = getKeyForValue(lastStatusMap, selectedQcDisplay);
        if (qcKey == null) qcKey = selectedQcDisplay;

        // Reprocess / RETURN restarts at Bonding QC.
        // PASS continues normally. FAIL follows the normal Reject -> Rework flow.
        if (isCurrentProductReturnState()) {
            boolean isBonding =
                    stageKey != null && "bonding_qc".equalsIgnoreCase(stageKey.trim());
            boolean qcIsFail = "FAIL".equalsIgnoreCase(qcKey);

            if (ivFailedCardRework != null) {
                ivFailedCardRework.setEnabled(false);
                ivFailedCardRework.setVisibility(View.GONE);
            }

            if (isBonding && qcIsFail) {
                populateDefectsForStage("bonding_qc");

                if (defectsCard != null) {
                    defectsCard.setVisibility(View.VISIBLE);
                }

                if (rejectBtn != null) {
                    rejectBtn.setVisibility(View.VISIBLE);
                    rejectBtn.setEnabled(true);
                }

                if (updateStageBtn != null) {
                    updateStageBtn.setEnabled(false);
                }
            } else {
                if (defectsCard != null) {
                    defectsCard.setVisibility(View.GONE);
                }

                if (llDefectsContainer != null) {
                    llDefectsContainer.removeAllViews();
                }

                if (rejectBtn != null) {
                    rejectBtn.setEnabled(false);
                    rejectBtn.setVisibility(View.GONE);
                }

                evaluateUpdateButtonState();
            }

            return;
        }

        boolean qcIsFail = "FAIL".equalsIgnoreCase(qcKey);

        if (qcIsFail && stageKey != null) {
            populateDefectsForStage(stageKey);

            if (defectsCard != null) defectsCard.setVisibility(View.VISIBLE);

            if (rejectBtn != null) {
                rejectBtn.setVisibility(View.VISIBLE);
                rejectBtn.setEnabled(true);
            }

            if (updateStageBtn != null) updateStageBtn.setEnabled(false);

        } else {
            if (defectsCard != null) defectsCard.setVisibility(View.GONE);
            if (llDefectsContainer != null) llDefectsContainer.removeAllViews();
            if (rejectBtn != null) rejectBtn.setEnabled(false);
            evaluateUpdateButtonState();
        }
    }

    private void onRejectClicked() {
        if (selectedProduct == null) {
            Toast.makeText(this, "No product loaded", Toast.LENGTH_SHORT).show();
            return;
        }

        String selectedStageDisplay = scannedStage.getText() == null ? "" : scannedStage.getText().toString().trim();

        String stageToSend = getKeyForValue(lastStagesMap, selectedStageDisplay);
        if (stageToSend == null) {
            stageToSend = selectedStageDisplay.length() > 0 ? selectedStageDisplay : null;
        }
        boolean isPackaging =
                stageToSend != null
                        && "packaging".equalsIgnoreCase(stageToSend.trim());

        if (isAfterTapOrZipPass() && !isPackaging) {
            SnackbarHelper.showTopCenter(
                    this,
                    "FAIL is not allowed for previous QC stages after Tape Edge / Zip Cover QC has PASSed.",
                    false
            );
            return;
        }
        // A returned mattress may fail only at the mandatory Bonding QC restart.
        if (isCurrentProductReturnState()
                && (stageToSend == null
                || !"bonding_qc".equalsIgnoreCase(stageToSend.trim()))) {
            applyReturnRestartState();
            SnackbarHelper.showTopCenter(
                    this,
                    "Returned mattress must restart at Bonding QC.",
                    false
            );
            return;
        }

        String qcToSend = "FAIL";

        if (scannedQcStatus != null) scannedQcStatus.setText("FAIL", false);

        List<String> selectedDefects = new ArrayList<>();

        if (llDefectsContainer != null) {
            int childCount = llDefectsContainer.getChildCount();
            for (int i = 0; i < childCount; i++) {
                View v = llDefectsContainer.getChildAt(i);
                if (v instanceof CheckBox) {
                    CheckBox cb = (CheckBox) v;
                    if (cb.isChecked()) {
                        Object tag = cb.getTag();
                        if (tag != null) selectedDefects.add(tag.toString());
                    }
                }
            }
        }

        String remarks = etRemarks == null ? "" : (etRemarks.getText() == null ? "" : etRemarks.getText().toString().trim());

        if (selectedDefects.isEmpty()) {
            SnackbarHelper.showTopCenter(ScannerActivity.this, "? Please select atleast one defect points", false);
            return;
        }

        updateProductStageWithPayload(lastScannedTagId, stageToSend, qcToSend, selectedDefects, remarks, false);
    }

    private void populateDefectsForStage(String stageKey) {
        if (llDefectsContainer != null) llDefectsContainer.removeAllViews();

        List<Map<String, String>> defects = lastDefectsMap.get(stageKey);
        if (defects == null) defects = new ArrayList<>();

        List<String> existingDefects = null;
        if (selectedProduct != null && selectedProduct.getLatestDefectsPoints() != null) {
            existingDefects = selectedProduct.getLatestDefectsPoints();
        }

        if (defects.isEmpty()) {
            MaterialTextView tv = new MaterialTextView(this);
            tv.setText("No defect points configured for this stage.");
            if (llDefectsContainer != null) llDefectsContainer.addView(tv);
            return;
        }

        for (Map<String, String> d : defects) {
            String name = d.get("name");
            String value = d.get("value");

            CheckBox cb = new CheckBox(this);
            cb.setText(name);
            cb.setTag(value);

            if (existingDefects != null && value != null) {
                for (String ex : existingDefects) {
                    if (ex != null && ex.equalsIgnoreCase(value)) {
                        cb.setChecked(true);
                        break;
                    }
                }
            }

            cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
            });

            if (llDefectsContainer != null) llDefectsContainer.addView(cb);
        }
    }

    private void onUpdateClicked() {
        if (selectedProduct == null) {
            Toast.makeText(this, "No product loaded", Toast.LENGTH_SHORT).show();
            return;
        }

        String selectedStageDisplay = scannedStage.getText() == null
                ? ""
                : scannedStage.getText().toString().trim();

        String selectedQcDisplay = scannedQcStatus.getText() == null
                ? ""
                : scannedQcStatus.getText().toString().trim();

        String stageToSend = getKeyForValue(lastStagesMap, selectedStageDisplay);
        if (stageToSend == null) {
            stageToSend = selectedStageDisplay.length() > 0 ? selectedStageDisplay : null;
        }

        String qcToSend = getKeyForValue(lastStatusMap, selectedQcDisplay);
        if (qcToSend == null) {
            qcToSend = selectedQcDisplay.length() > 0 ? selectedQcDisplay : null;
        }

        boolean isPackagingFail =
                stageToSend != null
                        && "packaging".equalsIgnoreCase(stageToSend.trim())
                        && qcToSend != null
                        && "FAIL".equalsIgnoreCase(qcToSend.trim());

        if (isAfterTapOrZipPass()
                && qcToSend != null
                && "FAIL".equalsIgnoreCase(qcToSend.trim())
                && !isPackagingFail) {

            SnackbarHelper.showTopCenter(
                    this,
                    "FAIL is not allowed for previous QC stages after Tape Edge / Zip Cover QC has PASSed.",
                    false
            );
            return;
        }

        // A returned mattress must restart at Bonding QC.
        // PASS is submitted with Update. FAIL is submitted through Reject with defect points.
        if (isCurrentProductReturnState()) {
            boolean isBonding =
                    stageToSend != null
                            && "bonding_qc".equalsIgnoreCase(stageToSend.trim());

            if (!isBonding) {
                SnackbarHelper.showTopCenter(
                        this,
                        "Returned mattress must restart at Bonding QC.",
                        false
                );
                return;
            }

            if (qcToSend != null && "FAIL".equalsIgnoreCase(qcToSend.trim())) {
                SnackbarHelper.showTopCenter(
                        this,
                        "For Bonding FAIL, select defect points and use Reject.",
                        false
                );
                return;
            }

            if (qcToSend == null || !"PASS".equalsIgnoreCase(qcToSend.trim())) {
                SnackbarHelper.showTopCenter(
                        this,
                        "Select PASS or FAIL for Bonding QC.",
                        false
                );
                return;
            }
        }

        // RETURN can never be created from ScannerActivity.
        if ("RETURN".equalsIgnoreCase(qcToSend)
                || "RETURN".equalsIgnoreCase(selectedQcDisplay)) {
            SnackbarHelper.showTopCenter(
                    this,
                    "RETURN status can only be created from Reprocess.",
                    false
            );
            return;
        }

        // Reprocess stage can never be created from ScannerActivity.
        if ("reprocess".equalsIgnoreCase(stageToSend)
                || "reprocess".equalsIgnoreCase(selectedStageDisplay)) {
            SnackbarHelper.showTopCenter(
                    this,
                    "Reprocess stage can only be created from Reprocess.",
                    false
            );
            return;
        }

        List<String> selectedDefects = new ArrayList<>();

        if (llDefectsContainer != null) {
            int childCount = llDefectsContainer.getChildCount();

            for (int i = 0; i < childCount; i++) {
                View v = llDefectsContainer.getChildAt(i);

                if (v instanceof CheckBox) {
                    CheckBox cb = (CheckBox) v;

                    if (cb.isChecked()) {
                        Object tag = cb.getTag();

                        if (tag != null) {
                            selectedDefects.add(tag.toString());
                        }
                    }
                }
            }
        }

        String remarks = etRemarks == null
                ? ""
                : (etRemarks.getText() == null
                   ? ""
                   : etRemarks.getText().toString().trim());

        // Keep final copies because these values are used inside the dialog lambda.
        final String confirmedStage = stageToSend;
        final String confirmedQc = qcToSend;
        final String confirmedRemarks = remarks;
        final List<String> confirmedDefects = new ArrayList<>(selectedDefects);

        String stageDisplay = selectedStageDisplay == null
                ? ""
                : selectedStageDisplay.trim();

        String qcDisplay = selectedQcDisplay == null
                ? ""
                : selectedQcDisplay.trim();

        String confirmMessage =
                "Stage: " + stageDisplay
                        + "\nQC Status: " + qcDisplay
                        + "\n\nAre you sure you want to update this stage?";

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                ScannerActivity.this
        )
                .setTitle("Confirm Stage Update")
                .setMessage(confirmMessage)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Update", (dialog, which) -> {

                    if (isStageUpdateInProgress) {
                        return;
                    }

                    updateProductStageWithPayload(
                            lastScannedTagId,
                            confirmedStage,
                            confirmedQc,
                            confirmedDefects,
                            confirmedRemarks,
                            false
                    );
                })
                .show();
    }

    private void updateProductStageWithPayload(
            String tagId,
            String stageKey,
            String qcKey,
            List<String> defectsPoints,
            String remarks,
            boolean isReworkUpdate
    ) {
        if (isStageUpdateInProgress) {
            if (canUpdateUi()) {
                SnackbarHelper.showTopCenter(
                        ScannerActivity.this,
                        "An update is already in progress.",
                        false
                );
            }
            return;
        }

        if (tagId == null || tagId.trim().isEmpty()) {
            if (canUpdateUi()) {
                SnackbarHelper.showTopCenter(
                        ScannerActivity.this,
                        "RFID tag is missing. Please scan the product again.",
                        false
                );
            }
            return;
        }

        // The backend is the sole authority for stage-transition validation.
        final String requestStageKey =
                stageKey == null ? null : stageKey.trim();

        final String requestQcKey =
                qcKey == null ? null : qcKey.trim();

        // Final Android safety guard:
        // after Tape Edge / Zip Cover PASS, previous QC stages cannot FAIL,
        // but Packaging is explicitly allowed to FAIL before Packaging PASS.
        boolean isPackagingFail =
                requestStageKey != null
                        && "packaging".equalsIgnoreCase(requestStageKey)
                        && requestQcKey != null
                        && "FAIL".equalsIgnoreCase(requestQcKey);

        if (isAfterTapOrZipPass()
                && requestQcKey != null
                && "FAIL".equalsIgnoreCase(requestQcKey)
                && !isPackagingFail) {

            if (canUpdateUi()) {
                SnackbarHelper.showTopCenter(
                        ScannerActivity.this,
                        "FAIL is not allowed for previous QC stages after Tape Edge / Zip Cover QC has PASSed.",
                        false
                );
            }
            return;
        }

        // Final safety guard for a returned mattress:
        // it must restart at Bonding QC with either PASS or FAIL.
        if (isCurrentProductReturnState()) {
            boolean validRestartStatus =
                    requestQcKey != null
                            && ("PASS".equalsIgnoreCase(requestQcKey)
                            || "FAIL".equalsIgnoreCase(requestQcKey));

            boolean validRestart =
                    requestStageKey != null
                            && "bonding_qc".equalsIgnoreCase(requestStageKey)
                            && validRestartStatus;

            if (!validRestart) {
                if (canUpdateUi()) {
                    applyReturnRestartState();
                    SnackbarHelper.showTopCenter(
                            ScannerActivity.this,
                            "Returned mattress must restart at Bonding QC with PASS or FAIL.",
                            false
                    );
                }
                return;
            }
        }

        // RETURN must never be submitted from ScannerActivity, from any stage.
        if (requestQcKey != null && "RETURN".equalsIgnoreCase(requestQcKey)) {
            if (canUpdateUi()) {
                SnackbarHelper.showTopCenter(
                        ScannerActivity.this,
                        "RETURN status can only be handled from Reprocess.",
                        false
                );
            }
            return;
        }

        // Reprocess stage must never be submitted from ScannerActivity.
        if (requestStageKey != null && "reprocess".equalsIgnoreCase(requestStageKey)) {
            if (canUpdateUi()) {
                SnackbarHelper.showTopCenter(
                        ScannerActivity.this,
                        "Reprocess stage can only be handled from Reprocess.",
                        false
                );
            }
            return;
        }

        /*
         * UI policy only:
         * REWORK is submitted through the dedicated Rework action.
         * This is not a process-flow validation rule; backend remains the
         * authority for the actual online transition.
         */
        if (!isReworkUpdate
                && requestQcKey != null
                && "REWORK".equalsIgnoreCase(requestQcKey)) {

            if (canUpdateUi()) {
                SnackbarHelper.showTopCenter(
                        ScannerActivity.this,
                        "Invalid Action.",
                        false
                );
            }
            return;
        }

        UpdateStageRequest request =
                new UpdateStageRequest(
                        tagId,
                        requestStageKey,
                        requestQcKey,
                        defectsPoints,
                        remarks
                );

        isStageUpdateInProgress = true;
        setStageSubmissionUi(true);

        if (canUpdateUi() && scanStatusText != null) {
            scanStatusText.setText("Updating stage...");
            scanStatusText.setVisibility(View.VISIBLE);
        }

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);
        apiService.updateProductStage(request).enqueue(new Callback<TagResponse>() {
            @Override
            public void onResponse(Call<TagResponse> call, Response<TagResponse> response) {
                if (canUpdateUi() && scanStatusText != null) {
                    scanStatusText.setVisibility(View.GONE);
                }

                try {
                    if (response.isSuccessful() && response.body() != null) {
                        TagResponse body = response.body();

                        if (body.isSuccess()) {
                            final Product productToPrint = body.getProduct();

                            if (productToPrint == null) {
                                Log.w("API_RESPONSE", "Stage updated but product is NULL from server");

                                isStageUpdateInProgress = false;

                                if (!canUpdateUi()) {
                                    return;
                                }

                                setStageSubmissionUi(false);
                                SnackbarHelper.showTopCenter(
                                        ScannerActivity.this,
                                        "Stage updated successfully.",
                                        true
                                );
                                mainHandler.postDelayed(() -> {
                                    if (canUpdateUi()) clearUI();
                                }, 800);
                                return;
                            }

                            isStageUpdateInProgress = false;

                            if (!canUpdateUi()) {
                                return;
                            }

                            setStageSubmissionUi(false);
                            selectedProduct = productToPrint;

                            if (requestQcKey != null && requestQcKey.equalsIgnoreCase("REWORK")) {
                                SnackbarHelper.showTopCenter(
                                        ScannerActivity.this,
                                        "Status updated to REWORK",
                                        true
                                );
                                mainHandler.post(() -> {
                                    if (canUpdateUi()) clearUI();
                                });
                                return;
                            }

                            // FAIL should immediately show the failed card so the operator
                            // can send the same stage to REWORK without scanning again.
                            // FAIL never triggers automatic label printing.
                            if (requestQcKey != null && requestQcKey.equalsIgnoreCase("FAIL")) {
                                displayFailedProductDetails(tagId, selectedProduct);
                                SnackbarHelper.showTopCenter(
                                        ScannerActivity.this,
                                        "Product marked as FAIL",
                                        true
                                );
                                return;
                            }

                            displayProductDetails(tagId, selectedProduct);
                            SnackbarHelper.showTopCenter(
                                    ScannerActivity.this,
                                    "Stage updated successfully",
                                    true
                            );

                            List<String> printStages = Arrays.asList(
                                    "packaging",
                                    "tape_edge_qc",
                                    "zip_cover_qc"
                            );

                            boolean shouldOfferPrint =
                                    requestStageKey != null
                                            && requestQcKey != null
                                            && "PASS".equalsIgnoreCase(requestQcKey)
                                            && printStages.contains(requestStageKey.toLowerCase());

                            if (shouldOfferPrint) {
                                try {
                                    if (printerManager != null && printerManager.isConnected()) {
                                        synchronized (printLock) {
                                            isPrintDialogShown = true;
                                        }
                                        showConfirmPrintDialog(productToPrint);
                                    } else {
                                        synchronized (printLock) {
                                            isPrintDialogShown = true;
                                        }

                                        Toast.makeText(ScannerActivity.this,
                                                "Printer not connected ? attempting to connect...",
                                                Toast.LENGTH_LONG
                                        ).show();

                                        Log.d("PRINT_ERROR", "Printer not connected; attempting to connect now.");

                                        if (printerManager != null) {
                                            bgExecutor.execute(() -> {
                                                boolean connected = false;

                                                try {
                                                    try {
                                                        printerManager.connectBluetooth();
                                                    } catch (Exception connEx) {
                                                        Log.w("PRINT_ERROR", "connectBluetooth threw: " + connEx.getMessage(), connEx);
                                                    }

                                                    int attempts = 0;
                                                    while (attempts < 10) {
                                                        if (printerManager.isConnected()) {
                                                            connected = true;
                                                            break;
                                                        }

                                                        try {
                                                            Thread.sleep(500);
                                                        } catch (InterruptedException ignored) {
                                                            break;
                                                        }

                                                        attempts++;
                                                    }

                                                    if (connected) {
                                                        Log.d("PRINT", "Printer connected after reconnect attempts");
                                                        runOnUiThread(() -> showConfirmPrintDialog(productToPrint));
                                                    } else {
                                                        Log.d("PRINT_ERROR", "Reconnect attempt failed after polling");
                                                        runOnUiThread(() -> Toast.makeText(ScannerActivity.this,
                                                                "Failed to connect to printer", Toast.LENGTH_LONG).show());

                                                        synchronized (printLock) {
                                                            isPrintDialogShown = false;
                                                        }
                                                    }

                                                } catch (Exception e) {
                                                    Log.e("PRINT_ERROR", "Background connect exception: " + e.getMessage(), e);
                                                    runOnUiThread(() -> Toast.makeText(ScannerActivity.this,
                                                            "Printer reconnect error: " + e.getMessage(), Toast.LENGTH_LONG).show());

                                                    synchronized (printLock) {
                                                        isPrintDialogShown = false;
                                                    }
                                                }
                                            });
                                        } else {
                                            synchronized (printLock) {
                                                isPrintDialogShown = false;
                                            }
                                        }
                                    }
                                } catch (Exception e) {
                                    Log.e("PRINT_ERROR", "Failed to print label: " + e.getMessage(), e);
                                    Toast.makeText(ScannerActivity.this,
                                            "Failed to print label: " + e.getMessage(),
                                            Toast.LENGTH_LONG
                                    ).show();

                                    synchronized (printLock) {
                                        isPrintDialogShown = false;
                                    }
                                }
                            }

                            if (updateStageBtn != null) updateStageBtn.setEnabled(false);

                            mainHandler.postDelayed(() -> {
                                synchronized (printLock) {
                                    if (!isPrintDialogShown) {
                                        clearUI();
                                    } else {
                                        Log.d("UI_CLEAR", "Skipping clearUI because print dialog is shown");
                                    }
                                }
                            }, 1000);

                            return;

                        } else {
                            String serverMessage = body.getMessage() != null
                                    ? body.getMessage()
                                    : "Stage update rejected by server";

                            isStageUpdateInProgress = false;
                            Log.e("API_ERROR", "updateProductStage rejected by server: " + serverMessage);

                            if (canUpdateUi()) {
                                setStageSubmissionUi(false);
                                SnackbarHelper.showTopCenter(
                                        ScannerActivity.this,
                                        serverMessage,
                                        false
                                );
                            }
                            return;
                        }
                    }

                    String parsedMessage = "? Invalid stage";

                    if (response.errorBody() != null) {
                        try {
                            String errorJson = response.errorBody().string();

                            if (!errorJson.isEmpty()) {
                                try {
                                    JSONObject json = new JSONObject(errorJson);

                                    if (json.has("message") && !json.isNull("message")) {
                                        parsedMessage = "? " + json.getString("message");
                                    } else if (json.has("errors") && !json.isNull("errors")) {
                                        JSONObject errors = json.getJSONObject("errors");
                                        StringBuilder sb = new StringBuilder();
                                        Iterator<String> keys = errors.keys();

                                        while (keys.hasNext()) {
                                            String key = keys.next();
                                            JSONArray arr = errors.optJSONArray(key);

                                            if (arr != null) {
                                                for (int i = 0; i < arr.length(); i++) {
                                                    if (sb.length() > 0) sb.append(" ? ");
                                                    sb.append(arr.optString(i));
                                                }
                                            } else {
                                                String val = errors.optString(key, "");
                                                if (!val.isEmpty()) {
                                                    if (sb.length() > 0) sb.append(" ? ");
                                                    sb.append(val);
                                                }
                                            }
                                        }

                                        String joined = sb.toString();
                                        parsedMessage = joined.isEmpty() ? "? Validation error" : "? " + joined;
                                    } else {
                                        parsedMessage = "? " + errorJson;
                                    }

                                } catch (JSONException je) {
                                    String raw = errorJson.trim();
                                    if (raw.length() > 300) raw = raw.substring(0, 300) + "...";
                                    parsedMessage = "? " + raw;
                                }
                            }

                        } catch (IOException ioe) {
                            Log.e("API_ERROR", "Failed to read errorBody", ioe);
                        }
                    } else if (response.body() != null && !response.body().isSuccess()) {
                        parsedMessage = response.body().getMessage() != null
                                ? "? " + response.body().getMessage()
                                : parsedMessage;
                    }

                    isStageUpdateInProgress = false;
                    Log.e(
                            "API_ERROR",
                            "updateProductStage failed: HTTP "
                                    + response.code()
                                    + " - "
                                    + parsedMessage
                    );

                    if (canUpdateUi()) {
                        setStageSubmissionUi(false);
                        SnackbarHelper.showTopCenter(
                                ScannerActivity.this,
                                parsedMessage,
                                false
                        );
                    }

                } catch (Exception e) {
                    isStageUpdateInProgress = false;
                    Log.e("API_ERROR", "Unhandled exception in onResponse", e);

                    if (canUpdateUi()) {
                        setStageSubmissionUi(false);
                        SnackbarHelper.showTopCenter(
                                ScannerActivity.this,
                                "Unexpected response from server",
                                false
                        );
                    }
                }
            }

            @Override
            public void onFailure(Call<TagResponse> call, Throwable t) {
                isStageUpdateInProgress = false;
                Log.e("API_ERROR", "Failed to update stage through backend API.", t);

                if (!canUpdateUi()) {
                    return;
                }

                if (scanStatusText != null) {
                    scanStatusText.setVisibility(View.GONE);
                }

                setStageSubmissionUi(false);

                SnackbarHelper.showTopCenter(
                        ScannerActivity.this,
                        "Unable to reach server. Stage was not updated.",
                        false
                );

                if (isReworkUpdate && ivFailedCardRework != null) {
                    ivFailedCardRework.setEnabled(true);
                }
            }
        });
    }

    /**
     * True only while the latest persisted product state is Reprocess / RETURN.
     *
     * RETURN is created only by the dedicated Reprocess flow. In ScannerActivity
     * this state is not permanently locked: the mattress must restart at
     * Bonding QC, where the operator may choose PASS or FAIL.
     */
    private boolean isCurrentProductReturnState() {
        if (selectedProduct == null) return false;

        String latestStage = selectedProduct.getLatestStage();
        String latestStatus = selectedProduct.getLatestStatus();

        return latestStage != null
                && latestStatus != null
                && "reprocess".equalsIgnoreCase(latestStage.trim())
                && "RETURN".equalsIgnoreCase(latestStatus.trim());
    }

    /**
     * Apply the restricted restart UI for a mattress that is currently
     * Reprocess / RETURN.
     *
     * The current Reprocess / RETURN values remain visible. The dropdown adapters
     * are populated separately with the valid restart values:
     * Bonding QC with PASS or FAIL.
     */
    private void applyReturnRestartState() {
        if (!canUpdateUi()) return;

        if (scannedStage != null && scannedStage.isEnabled()) {
            scannedStage.setHint("Select Bonding QC");
        }

        if (scannedQcStatus != null && scannedQcStatus.isEnabled()) {
            scannedQcStatus.setHint("Select PASS / FAIL");
        }

        if (etRemarks != null) {
            etRemarks.setEnabled(true);
        }

        if (updateStageBtn != null) {
            updateStageBtn.setVisibility(View.VISIBLE);
            updateStageBtn.setEnabled(false);
        }

        // Before a restart choice is made, keep Reject hidden.
        // handleQcStageSelection() will show it when Bonding QC / FAIL is selected.
        if (rejectBtn != null) {
            rejectBtn.setEnabled(false);
            rejectBtn.setVisibility(View.GONE);
        }

        if (ivFailedCardRework != null) {
            ivFailedCardRework.setEnabled(false);
            ivFailedCardRework.setVisibility(View.GONE);
        }

        if (defectsCard != null) defectsCard.setVisibility(View.GONE);
        if (llDefectsContainer != null) llDefectsContainer.removeAllViews();
    }

    /**
     * Returns true when the latest persisted state is
     * Tape Edge QC / PASS or Zip Cover QC / PASS.
     *
     * Previous QC stages must not FAIL after this point,
     * but Packaging is allowed to PASS or FAIL.
     */
    private boolean isAfterTapOrZipPass() {
        if (selectedProduct == null) return false;

        String latestStage = selectedProduct.getLatestStage();
        String latestStatus = selectedProduct.getLatestStatus();

        if (latestStage == null || latestStatus == null) return false;

        String stage = latestStage.trim();
        String status = latestStatus.trim();

        boolean tapOrZipStage =
                "tape_edge_qc".equalsIgnoreCase(stage)
                        || "zip_cover_qc".equalsIgnoreCase(stage)
                        || "tap".equalsIgnoreCase(stage)
                        || "tape".equalsIgnoreCase(stage)
                        || "tapage".equalsIgnoreCase(stage)
                        || "zip".equalsIgnoreCase(stage);

        return tapOrZipStage && "PASS".equalsIgnoreCase(status);
    }

    private boolean canUpdateUi() {
        return !isFinishing() && !isDestroyed();
    }

    private void setStageSubmissionUi(boolean saving) {
        if (!canUpdateUi()) {
            return;
        }

        if (updateStageBtn != null) {
            updateStageBtn.setEnabled(!saving);
        }

        if (rejectBtn != null) {
            rejectBtn.setEnabled(!saving);
        }

        if (ivFailedCardRework != null) {
            ivFailedCardRework.setEnabled(!saving);
        }

        if (saving) {
            return;
        }

        if (isCurrentProductReturnState()) {
            applyReturnRestartState();
        }

        evaluateUpdateButtonState();
        handleQcStageSelection();
    }

    private void showNoProductFound(String tagId) {
        hideEmptyScanState();

        lastScannedTagId = tagId;
        selectedProduct = null;

        if (qaCode != null) qaCode.setText("-");
        if (scannedProduct != null) scannedProduct.setText("No product found");
        if (scannedProductSKU != null) scannedProductSKU.setText("-");
        if (scannedActualFoamSize != null) scannedActualFoamSize.setText("-");
        if (scannedSize != null) scannedSize.setText("Unknown");
        if (scannedStatus != null) scannedStatus.setText("N/A");

        if (scannedStage != null) scannedStage.setText("", false);
        if (scannedQcStatus != null) scannedQcStatus.setText("", false);

        if (scanResultCard != null) scanResultCard.setVisibility(View.VISIBLE);
        if (failedResultCard != null) failedResultCard.setVisibility(View.GONE);
        if (ivCardPrint != null) ivCardPrint.setVisibility(View.GONE);
        if (ivCardClear != null) ivCardClear.setVisibility(View.VISIBLE);
        if (ivFailedCardRework != null) ivFailedCardRework.setVisibility(View.GONE);

        hideProductEditor();
        if (actualFoamSizeEditLayout != null) actualFoamSizeEditLayout.setVisibility(View.GONE);
        if (actualFoamSizeEditButtons != null) actualFoamSizeEditButtons.setVisibility(View.GONE);
        if (etActualFoamSizeEdit != null) etActualFoamSizeEdit.setText("");
        if (etRemarks != null) etRemarks.setText("");
        if (llDefectsContainer != null) llDefectsContainer.removeAllViews();
        if (defectsCard != null) defectsCard.setVisibility(View.GONE);

        if (updateStageBtn != null) updateStageBtn.setEnabled(false);
        if (rejectBtn != null) rejectBtn.setEnabled(false);
    }

    private void clearUI() {
        hideProductEditor();

        if (scannedProduct != null) scannedProduct.setText("-");
        if (scannedStage != null) scannedStage.setText("", false);
        if (scannedQcStatus != null) scannedQcStatus.setText("", false);
        if (scannedActualFoamSize != null) scannedActualFoamSize.setText("-");
        if (scannedSize != null) scannedSize.setText("-");
        if (scannedStatus != null) scannedStatus.setText("-");
        if (scanResultCard != null) scanResultCard.setVisibility(View.GONE);
        if (failedResultCard != null) failedResultCard.setVisibility(View.GONE);

        if (updateStageBtn != null) updateStageBtn.setEnabled(false);
        if (rejectBtn != null) rejectBtn.setEnabled(false);
        if (etRemarks != null) etRemarks.setText("");
        if (defectsCard != null) defectsCard.setVisibility(View.GONE);
        if (llDefectsContainer != null) llDefectsContainer.removeAllViews();

        if (actualFoamSizeEditLayout != null) actualFoamSizeEditLayout.setVisibility(View.GONE);
        if (actualFoamSizeEditButtons != null) actualFoamSizeEditButtons.setVisibility(View.GONE);
        if (etActualFoamSizeEdit != null) etActualFoamSizeEdit.setText("");

        if (ivCardClear != null) ivCardClear.setVisibility(View.GONE);
        if (ivCardPrint != null) ivCardPrint.setVisibility(View.GONE);

        selectedProduct = null;
        lastScannedTagId = null;

        showEmptyScanState();

        Toast.makeText(this, "Cleared product details", Toast.LENGTH_SHORT).show();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        for (int hwKey : HARDWARE_KEYS) {
            if (keyCode == hwKey) {
                if (!isScanning) startRFIDScan();
                else stopRFIDScan();
                return true;
            }
        }

        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (mDevice != null && !mDevice.open()) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();

        stopRFIDScan();

        if (mDevice != null) {
            mDevice.close();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        stopRFIDScan();

        if (printerManager != null && printerManager.isConnected()) {
            printerManager.disconnect();
        }

        bgExecutor.shutdownNow();
    }

    private void fetchStagesAndStatuses(String latestStage, String latestStatus, String latestRemarks) {
        if (isFinishing() || isDestroyed()) return;

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);
        StagesStatusRequest request =
                new StagesStatusRequest(latestStage, latestStatus, latestRemarks);

        apiService.getStagesAndStatus(request).enqueue(new Callback<StagesStatusResponse>() {
            @Override
            public void onResponse(Call<StagesStatusResponse> call, Response<StagesStatusResponse> response) {
                if (isFinishing() || isDestroyed()) return;

                if (response.isSuccessful()
                        && response.body() != null
                        && response.body().isSuccess()) {

                    applyStagesStatusToUi(response.body(), latestStage, latestStatus);
                    return;
                }

                Toast.makeText(
                        ScannerActivity.this,
                        "Error fetching stages/status",
                        Toast.LENGTH_LONG
                ).show();

                if (updateStageBtn != null) {
                    updateStageBtn.setEnabled(false);
                }
            }

            @Override
            public void onFailure(Call<StagesStatusResponse> call, Throwable t) {
                if (isFinishing() || isDestroyed()) return;

                Log.e("API_ERROR", "Stages/status API request failed.", t);

                Toast.makeText(
                        ScannerActivity.this,
                        "Unable to reach server. Please check the internet connection.",
                        Toast.LENGTH_LONG
                ).show();

                if (updateStageBtn != null) {
                    updateStageBtn.setEnabled(false);
                }
            }
        });
    }


    private void applyStagesStatusToUi(
            @Nullable StagesStatusResponse response,
            @Nullable String latestStage,
            @Nullable String latestStatus
    ) {
        if (isFinishing() || isDestroyed()) return;

        List<String> stagesList = new ArrayList<>();
        List<String> qcList = new ArrayList<>();

        lastStagesMap = null;
        lastStatusMap = null;
        lastDefectsMap.clear();

        List<String> allowedStageKeys = new ArrayList<>();

        if (response != null && response.isSuccess() && response.getData() != null) {
            StagesStatusResponse.Data data = response.getData();

            if (data.getStages() != null) {
                lastStagesMap = data.getStages();

                // Normal ScannerActivity must never offer the Reprocess stage.
                for (Map.Entry<String, String> entry : data.getStages().entrySet()) {
                    String key = entry.getKey();
                    String value = entry.getValue();

                    if (key != null && "reprocess".equalsIgnoreCase(key.trim())) {
                        continue;
                    }

                    if (value != null && "reprocess".equalsIgnoreCase(value.trim())) {
                        continue;
                    }

                    if (value != null) {
                        stagesList.add(value);
                    }
                }
            }

            if (data.getStatus() != null) {
                // Keep the full map for key/display conversion. RETURN and REWORK are action-only and never selectable here.
                lastStatusMap = data.getStatus();

                for (Map.Entry<String, String> entry : data.getStatus().entrySet()) {
                    String key = entry.getKey();
                    String value = entry.getValue();

                    if ("RETURN".equalsIgnoreCase(key)
                            || "REWORK".equalsIgnoreCase(key)
                            || (value != null && "RETURN".equalsIgnoreCase(value))
                            || (value != null && "REWORK".equalsIgnoreCase(value))) {
                        continue;
                    }

                    if (value != null) {
                        qcList.add(value);
                    }
                }
            }

            if (data.getDefectPoints() != null) {
                lastDefectsMap.putAll(data.getDefectPoints());
            }

            if (data.getAllowedStages() != null) {
                allowedStageKeys = data.getAllowedStages();
            }
        }

        lastAllowedStageKeys = new ArrayList<>(allowedStageKeys);
        PrefHelper.saveAllowedStages(ScannerActivity.this, allowedStageKeys);

        final boolean returnRestartState =
                (latestStage != null && "reprocess".equalsIgnoreCase(latestStage.trim()))
                        && (latestStatus != null && "RETURN".equalsIgnoreCase(latestStatus.trim()));

        /*
         * Returned mattress workflow:
         * current display remains Reprocess / RETURN,
         * but selectable next values are Bonding QC with PASS or FAIL.
         */
        if (returnRestartState) {
            List<String> restartStages = new ArrayList<>();
            String bondingDisplay = getValueForKey(lastStagesMap, "bonding_qc");

            if (bondingDisplay != null) {
                restartStages.add(bondingDisplay);
            }

            stagesList = restartStages;

            List<String> restartStatuses = new ArrayList<>();

            String passDisplay = getValueForKey(lastStatusMap, "PASS");
            if (passDisplay == null && lastStatusMap != null && lastStatusMap.containsKey("PASS")) {
                passDisplay = lastStatusMap.get("PASS");
            }

            String failDisplay = getValueForKey(lastStatusMap, "FAIL");
            if (failDisplay == null && lastStatusMap != null && lastStatusMap.containsKey("FAIL")) {
                failDisplay = lastStatusMap.get("FAIL");
            }

            if (passDisplay != null) {
                restartStatuses.add(passDisplay);
            }

            if (failDisplay != null) {
                restartStatuses.add(failDisplay);
            }

            qcList = restartStatuses;
        }

        String displayStage = null;

        if (latestStage != null && lastStagesMap != null) {
            displayStage = getValueForKey(lastStagesMap, latestStage);
        }

        if (displayStage == null && latestStage != null) {
            displayStage = latestStage;
        }

        // For normal states, the current stage may remain visible in the dropdown list.
        // For Reprocess / RETURN, keep Reprocess visible only as current text, never as a choice.
        if (!returnRestartState
                && displayStage != null
                && !stagesList.contains(displayStage)
                && !"reprocess".equalsIgnoreCase(displayStage.trim())) {
            stagesList.add(0, displayStage);
        }

        ArrayAdapter<String> stageAdapter = new ArrayAdapter<>(
                ScannerActivity.this,
                android.R.layout.simple_dropdown_item_1line,
                stagesList
        );

        scannedStage.setAdapter(stageAdapter);
        scannedStage.setThreshold(0);

        ArrayAdapter<String> qcAdapter = new ArrayAdapter<>(
                ScannerActivity.this,
                android.R.layout.simple_dropdown_item_1line,
                qcList
        );

        scannedQcStatus.setAdapter(qcAdapter);
        scannedQcStatus.setThreshold(0);

        scannedStage.setText("", false);
        scannedQcStatus.setText("", false);

        if (displayStage != null) {
            String fs = displayStage;
            scannedStage.post(() -> scannedStage.setText(fs, false));
        }

        if (latestStatus != null) {
            String displayStatus = getValueForKey(lastStatusMap, latestStatus);

            if (displayStatus == null) {
                displayStatus = latestStatus;
            }

            String finalDisplayStatus = displayStatus;
            scannedQcStatus.post(() -> scannedQcStatus.setText(finalDisplayStatus, false));
        }

        boolean isUserAllowed;

        if (returnRestartState) {
            // Permission must be checked against the NEXT required stage, not current Reprocess.
            isUserAllowed = allowedStageKeys == null || allowedStageKeys.isEmpty();

            if (!isUserAllowed) {
                for (String k : allowedStageKeys) {
                    if (k != null && "bonding_qc".equalsIgnoreCase(k.trim())) {
                        isUserAllowed = true;
                        break;
                    }
                }
            }

            scannedStage.setEnabled(isUserAllowed && !stagesList.isEmpty());
            scannedQcStatus.setEnabled(isUserAllowed && !qcList.isEmpty());

            if (!isUserAllowed) {
                scannedStage.setHint("Bonding QC permission required");
                scannedQcStatus.setHint("Read-only");
            } else {
                scannedStage.setHint("Select Bonding QC");
                scannedQcStatus.setHint("Select PASS / FAIL");
            }

            applyReturnRestartState();
            evaluateUpdateButtonState();
            return;
        }

        isUserAllowed = false;

        if (latestStage != null && allowedStageKeys != null && !allowedStageKeys.isEmpty()) {
            for (String k : allowedStageKeys) {
                if (k != null && k.equalsIgnoreCase(latestStage)) {
                    isUserAllowed = true;
                    break;
                }
            }
        } else {
            isUserAllowed = true;
        }

        scannedStage.setEnabled(isUserAllowed);

        if (!isUserAllowed) {
            scannedStage.setHint("Stage (read-only)");
        } else {
            scannedStage.setHint("");
        }

        scannedQcStatus.setEnabled(true);

        handleQcStageSelection();
        applyLockingByStage(latestStage, latestStatus);
        evaluateUpdateButtonState();
    }

    private String getValueForKey(Map<String, String> map, String key) {
        if (map == null || key == null) return null;

        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getKey().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }

        return null;
    }

    private String getKeyForValue(Map<String, String> map, String displayValue) {
        if (map == null || displayValue == null) return null;

        String trimmed = displayValue.trim();

        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getValue() != null && e.getValue().equalsIgnoreCase(trimmed)) {
                return e.getKey();
            }

            if (e.getKey() != null && e.getKey().equalsIgnoreCase(trimmed)) {
                return e.getKey();
            }
        }

        return null;
    }

    private void updateProductEditIconsVisibility(@Nullable String stageKeyOrDisplay) {
        boolean hideEditors = false;

        if (stageKeyOrDisplay != null) {
            String s = stageKeyOrDisplay.trim();

            if ("packaging".equalsIgnoreCase(s)) {
                hideEditors = true;
            } else {
                String possibleKey = getKeyForValue(lastStagesMap, s);

                if (possibleKey != null
                        && "packaging".equalsIgnoreCase(possibleKey)) {
                    hideEditors = true;
                }
            }
        }

        final int vis = hideEditors
                ? View.GONE
                : View.VISIBLE;

        boolean hasQaCodeEditPermission = hasQaCodeEditPermission();

        if (ivEditProduct != null) {
            ivEditProduct.setVisibility(
                    !hideEditors && hasQaCodeEditPermission
                            ? View.VISIBLE
                            : View.GONE
            );
        }

        if (ivEditActualFoamSize != null) {
            ivEditActualFoamSize.setVisibility(vis);
        }

        if (hideEditors || !hasQaCodeEditPermission) {
            hideProductEditor();
        }

        if (hideEditors) {
            if (actualFoamSizeEditLayout != null) {
                actualFoamSizeEditLayout.setVisibility(View.GONE);
            }

            if (actualFoamSizeEditButtons != null) {
                actualFoamSizeEditButtons.setVisibility(View.GONE);
            }

            if (etActualFoamSizeEdit != null) {
                etActualFoamSizeEdit.setText("");
            }

            hideKeyboard(etActualFoamSizeEdit);
        }
    }

    private boolean hasQaCodeEditPermission() {
        return PrefHelper.hasPermission(this, PERMISSION_QA_CODE_EDIT);
    }

    private void evaluateUpdateButtonState() {
        if (updateStageBtn == null) return;

        String stageDisplay = scannedStage.getText() == null
                ? ""
                : scannedStage.getText().toString().trim();

        String qcDisplay = scannedQcStatus.getText() == null
                ? ""
                : scannedQcStatus.getText().toString().trim();

        if (selectedProduct == null) {
            updateStageBtn.setEnabled(false);
            return;
        }

        String stageKey = getKeyForValue(lastStagesMap, stageDisplay);
        if (stageKey == null) stageKey = stageDisplay;

        String qcKey = getKeyForValue(lastStatusMap, qcDisplay);
        if (qcKey == null) qcKey = qcDisplay;
        if (qcKey == null) qcKey = "";

        // Reprocess / RETURN restarts at Bonding QC.
        // PASS uses Update. FAIL uses Reject after selecting defect points.
        if (isCurrentProductReturnState()) {
            boolean userCanBonding = lastAllowedStageKeys == null || lastAllowedStageKeys.isEmpty();

            if (!userCanBonding) {
                for (String s : lastAllowedStageKeys) {
                    if (s != null && "bonding_qc".equalsIgnoreCase(s.trim())) {
                        userCanBonding = true;
                        break;
                    }
                }
            }

            boolean isBonding =
                    userCanBonding
                            && "bonding_qc".equalsIgnoreCase(stageKey);

            boolean passSelected = "PASS".equalsIgnoreCase(qcKey);
            boolean failSelected = "FAIL".equalsIgnoreCase(qcKey);

            updateStageBtn.setVisibility(View.VISIBLE);
            updateStageBtn.setEnabled(isBonding && passSelected);

            if (!failSelected && rejectBtn != null) {
                rejectBtn.setEnabled(false);
                rejectBtn.setVisibility(View.GONE);
            }

            return;
        }

        if (isStageLocked(
                selectedProduct.getLatestStage(),
                selectedProduct.getLatestStatus()
        )) {
            updateStageBtn.setEnabled(false);
            return;
        }

        boolean hasStage = stageDisplay.length() > 0;
        boolean hasQC = qcDisplay.length() > 0;

        if ("RETURN".equalsIgnoreCase(qcKey)
                || "REWORK".equalsIgnoreCase(qcKey)
                || "FAIL".equalsIgnoreCase(qcKey)) {
            updateStageBtn.setEnabled(false);
            return;
        }

        try {
            List<String> allowedStageKeys = lastAllowedStageKeys;

            if (allowedStageKeys != null && !allowedStageKeys.isEmpty()) {
                String selectedStageKey = stageKey;

                boolean isAllowed = false;

                for (String s : allowedStageKeys) {
                    if (s != null && selectedStageKey != null
                            && s.trim().equalsIgnoreCase(selectedStageKey.trim())) {
                        isAllowed = true;
                        break;
                    }
                }

                if (!isAllowed) {
                    updateStageBtn.setEnabled(false);
                    return;
                }
            }
        } catch (Exception ignored) {
        }

        if (scannedStage.isEnabled()) {
            updateStageBtn.setEnabled(
                    hasStage
                            && hasQC
                            && !"PENDING".equalsIgnoreCase(qcKey)
            );
            return;
        }

        if (!scannedStage.isEnabled()) {
            updateStageBtn.setEnabled("PASS".equalsIgnoreCase(qcKey));
            return;
        }

        updateStageBtn.setEnabled(false);
    }

    private void showConfirmPrintDialog(final Product product) {
        if (product == null) {
            Toast.makeText(this, "Product not available. Cannot print.", Toast.LENGTH_SHORT).show();
            Log.w("PRINT_BLOCKED", "Product is null, print skipped");
            return;
        }

        synchronized (printLock) {
            isPrintDialogShown = true;
        }

        androidx.appcompat.app.AlertDialog dlg = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Confirm Print")
                .setMessage("Do you want to take print?")
                .setPositiveButton("Yes", (dialog, which) -> bgExecutor.execute(() -> {
                    try {
                        printerManager.printProductLabel(
                                product.getQAcode(),
                                product.getProductName(),
                                product.getSize(),
                                product.getLatestStage(),
                                product.getLatestStatus(),
                                product.getSku(),
                                product.getReferenceCode()
                        );

                        Log.d("PRINT_SUCCESS", "Label printed successfully for QA: " + product.getQAcode());

                    } catch (Exception e) {
                        Log.e("PRINT_ERROR", "Failed to print", e);
                        runOnUiThread(() -> Toast.makeText(ScannerActivity.this,
                                "Print failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
                    }
                }))
                .setNegativeButton("No", null)
                .create();

        dlg.setOnDismissListener(dialog -> {
            synchronized (printLock) {
                isPrintDialogShown = false;
            }

            mainHandler.post(() -> {
                if (selectedProduct == null || !Objects.equals(selectedProduct.getQAcode(), product.getQAcode())) {
                    clearUI();
                }
            });
        });

        dlg.show();
    }

    private void populateDefectsReadOnly(String stageKey, List<String> defectKeys) {
        if (llDefectsContainer == null) return;
        llDefectsContainer.removeAllViews();

        List<String> names = new ArrayList<>();

        if (defectKeys != null && !defectKeys.isEmpty()) {
            for (String dKey : defectKeys) {
                String foundName = null;

                if (stageKey != null && lastDefectsMap.containsKey(stageKey)) {
                    List<Map<String, String>> defs = lastDefectsMap.get(stageKey);

                    if (defs != null) {
                        for (Map<String, String> m : defs) {
                            String value = m.get("value");
                            String name = m.get("name");

                            if (value != null && value.equalsIgnoreCase(dKey)) {
                                foundName = name;
                                break;
                            }
                        }
                    }
                }

                names.add(foundName != null ? foundName : dKey);
            }
        } else {
            if (stageKey != null && lastDefectsMap.containsKey(stageKey)) {
                List<Map<String, String>> defs = lastDefectsMap.get(stageKey);

                if (defs != null) {
                    for (Map<String, String> m : defs) {
                        String name = m.get("name");
                        if (name != null) names.add(name);
                    }
                }
            }
        }

        if (names.isEmpty()) {
            MaterialTextView tv = new MaterialTextView(this);
            tv.setText("No defect points recorded for this product.");
            tv.setPadding(0, dpToPx(4), 0, dpToPx(4));
            llDefectsContainer.addView(tv);
            return;
        }

        for (String n : names) {
            MaterialTextView tv = new MaterialTextView(this);
            tv.setText("? " + n);
            tv.setTextSize(14);
            tv.setPadding(0, dpToPx(4), 0, dpToPx(4));
            llDefectsContainer.addView(tv);
        }
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    private void hideProductEditor() {
        if (productEditDialog != null && productEditDialog.isShowing()) {
            productEditDialog.dismiss();
        }

        productEditDialog = null;
    }

    private void showKeyboard(View v) {
        if (v == null) return;

        v.post(() -> {
            v.requestFocus();

            InputMethodManager imm =
                    (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);

            if (imm != null) {
                imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void hideKeyboard(View v) {
        if (v == null) return;

        InputMethodManager imm =
                (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);

        if (imm != null && getCurrentFocus() != null) {
            imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        }
    }

    private void saveProductFields(@Nullable String tagId,
                                   @Nullable String productName,
                                   @Nullable String sku,
                                   @Nullable String size,
                                   @Nullable String lastCode,
                                   @Nullable String actualFoamSize,
                                   @Nullable String qaEditDescription,
                                   @NonNull Runnable onSuccess,
                                   @NonNull java.util.function.Consumer<String> onError) {

        if (isProductDetailsUpdateInProgress) {
            if (canUpdateUi()) {
                onError.accept("Another product update is already in progress.");
            }
            return;
        }

        if (tagId == null || tagId.trim().isEmpty()) {
            if (canUpdateUi()) {
                onError.accept("RFID tag is missing. Please scan the product again.");
            }
            return;
        }

        isProductDetailsUpdateInProgress = true;

        if (canUpdateUi()) {
            if (btnSaveActualFoamSize != null) btnSaveActualFoamSize.setEnabled(false);

            if (scanStatusText != null) {
                scanStatusText.setText("Saving...");
                scanStatusText.setVisibility(View.VISIBLE);
            }
        }

        UpdateProductDetailsRequest req =
                new UpdateProductDetailsRequest(
                        tagId,
                        productName,
                        sku,
                        size,
                        lastCode,
                        actualFoamSize,
                        qaEditDescription
                );

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);

        apiService.updateProductDetails(req).enqueue(new Callback<TagResponse>() {
            @Override
            public void onResponse(Call<TagResponse> call, Response<TagResponse> response) {
                if (canUpdateUi() && scanStatusText != null) {
                    scanStatusText.setVisibility(View.GONE);
                }

                try {
                    if (response.isSuccessful()
                            && response.body() != null
                            && response.body().isSuccess()) {

                        TagResponse body = response.body();

                        Product productForUi =
                                body.getProduct() != null
                                        ? body.getProduct()
                                        : selectedProduct;

                        applyProductFieldChanges(
                                productForUi,
                                productName,
                                sku,
                                size,
                                lastCode,
                                actualFoamSize
                        );

                        isProductDetailsUpdateInProgress = false;

                        if (!canUpdateUi()) {
                            return;
                        }

                        if (productForUi != null) {
                            selectedProduct = productForUi;
                        }

                        applyProductDetailsToUi(
                                productName,
                                sku,
                                size,
                                actualFoamSize
                        );

                        // Backend is authoritative for the regenerated QA Code.
                        if (productForUi != null
                                && qaCode != null
                                && productForUi.getQAcode() != null) {
                            qaCode.setText(productForUi.getQAcode());
                        }

                        onSuccess.run();

                        if (body.isQaCodeUpdated()) {
                            showQaCodeChangedAlert(productForUi);
                        } else {
                            SnackbarHelper.showTopCenter(
                                    ScannerActivity.this,
                                    "Product updated",
                                    true
                            );
                        }

                        return;
                    }

                    String errMsg = "Failed to update product";

                    if (response.errorBody() != null) {
                        try {
                            String raw = response.errorBody().string();
                            if (!raw.isEmpty()) {
                                try {
                                    JSONObject errorJson = new JSONObject(raw);
                                    String serverMessage = errorJson.optString("message", "").trim();
                                    if (!serverMessage.isEmpty()) {
                                        errMsg = serverMessage;
                                    } else {
                                        errMsg = raw.length() > 250
                                                ? raw.substring(0, 250) + "..."
                                                : raw;
                                    }
                                } catch (JSONException ignored) {
                                    errMsg = raw.length() > 250
                                            ? raw.substring(0, 250) + "..."
                                            : raw;
                                }
                            }
                        } catch (IOException ignored) {
                        }
                    } else if (response.body() != null) {
                        errMsg = response.body().getMessage() != null
                                ? response.body().getMessage()
                                : errMsg;
                    }

                    isProductDetailsUpdateInProgress = false;

                    if (canUpdateUi()) {
                        if (btnSaveActualFoamSize != null) btnSaveActualFoamSize.setEnabled(true);
                        onError.accept(errMsg);
                    }

                } catch (Exception e) {
                    isProductDetailsUpdateInProgress = false;
                    Log.e(
                            "API_ERROR",
                            "Unhandled exception in saveProductFields:onResponse",
                            e
                    );

                    if (canUpdateUi()) {
                        if (btnSaveActualFoamSize != null) btnSaveActualFoamSize.setEnabled(true);
                        onError.accept("Unexpected server response");
                    }
                }
            }

            @Override
            public void onFailure(Call<TagResponse> call, Throwable t) {
                isProductDetailsUpdateInProgress = false;
                Log.e("API_ERROR", "Product details API request failed.", t);

                if (!canUpdateUi()) {
                    return;
                }

                if (scanStatusText != null) {
                    scanStatusText.setVisibility(View.GONE);
                }

                if (btnSaveActualFoamSize != null) btnSaveActualFoamSize.setEnabled(true);

                onError.accept("Unable to reach server. Product was not updated.");
            }
        });
    }


    /**
     * Show a blocking confirmation only when the backend explicitly reports
     * qa_code_updated = true.
     */
    private void showQaCodeChangedAlert(@Nullable Product product) {

        if (!canUpdateUi()) {
            return;
        }

        String newQaCode = "";

        if (product != null && product.getQAcode() != null) {
            newQaCode = product.getQAcode().trim();
        }

        StringBuilder message = new StringBuilder(
                "QA Code has been changed successfully."
        );

        if (!newQaCode.isEmpty()) {
            message.append("\n\nNew QA Code:\n")
                    .append(newQaCode);
        }

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                ScannerActivity.this
        )
                .setTitle("QA Code Changed")
                .setMessage(message.toString())
                .setCancelable(false)
                .setPositiveButton("OK", (dialog, which) -> {

                    dialog.dismiss();

                    SnackbarHelper.showTopCenter(
                            ScannerActivity.this,
                            "Product details saved successfully",
                            true
                    );
                })
                .show();
    }


    private void applyProductFieldChanges(
            @Nullable Product product,
            @Nullable String productName,
            @Nullable String sku,
            @Nullable String size,
            @Nullable String lastCode,
            @Nullable String actualFoamSize
    ) {
        if (product == null) {
            return;
        }

        if (productName != null && !productName.trim().isEmpty()) {
            product.setProductName(productName.trim());
        }

        if (sku != null && !sku.trim().isEmpty()) {
            product.setSku(sku.trim());
        }

        if (size != null && !size.trim().isEmpty()) {
            product.setSize(size.trim());
        }

        if (lastCode != null) {
            product.setLastCode(lastCode.trim());
        }

        if (actualFoamSize != null) {
            product.setActualFoamSize(actualFoamSize.trim());
        }
    }


    private void applyProductDetailsToUi(
            @Nullable String productName,
            @Nullable String sku,
            @Nullable String size,
            @Nullable String actualFoamSize
    ) {
        if (productName != null && scannedProduct != null) {
            scannedProduct.setText(productName);
        }

        if (sku != null && scannedProductSKU != null) {
            scannedProductSKU.setText(sku);
        }

        if (size != null && scannedSize != null) {
            scannedSize.setText(size);
        }

        if (actualFoamSize != null && scannedActualFoamSize != null) {
            scannedActualFoamSize.setText(
                    actualFoamSize.trim().isEmpty() ? "-" : actualFoamSize.trim()
            );
        }

        if (actualFoamSizeEditLayout != null) {
            actualFoamSizeEditLayout.setVisibility(View.GONE);
            actualFoamSizeEditLayout.setError(null);
        }

        if (actualFoamSizeEditButtons != null) {
            actualFoamSizeEditButtons.setVisibility(View.GONE);
        }

        hideKeyboard(etActualFoamSizeEdit);

        if (btnSaveActualFoamSize != null) {
            btnSaveActualFoamSize.setEnabled(true);
        }
    }


    /**
     * REWORK is available only when the latest persisted result is FAIL
     * at Bonding QC, Tape Edge QC, Zip Cover QC, or Packaging.
     *
     * The backend performs the final cycle/history validation.
     */
    private boolean isReworkEligibleProduct(@Nullable Product product) {
        if (product == null) return false;

        String latestStatus = product.getLatestStatus();
        String latestStage = product.getLatestStage();

        if (latestStatus == null || !"FAIL".equalsIgnoreCase(latestStatus.trim())) {
            return false;
        }

        if (latestStage == null) {
            return false;
        }

        String stage = latestStage.trim().toLowerCase();

        return "bonding_qc".equals(stage)
                || "tape_edge_qc".equals(stage)
                || "zip_cover_qc".equals(stage)
                || "packaging".equals(stage);
    }

    private void onReworkClicked() {
        if (selectedProduct == null || lastScannedTagId == null) {
            Toast.makeText(this, "No failed product loaded", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!isReworkEligibleProduct(selectedProduct)) {
            if (ivFailedCardRework != null) {
                ivFailedCardRework.setEnabled(false);
                ivFailedCardRework.setVisibility(View.GONE);
            }

            SnackbarHelper.showTopCenter(
                    this,
                    "Rework is allowed only for failed Bonding, Tape Edge, Zip Cover or Packaging QC.",
                    false
            );
            return;
        }

        String displayStage = failedStage == null
                ? null
                : (failedStage.getText() == null
                   ? null
                   : failedStage.getText().toString().trim());

        String stageToSend = getKeyForValue(lastStagesMap, displayStage);

        if (stageToSend == null) {
            stageToSend = selectedProduct.getLatestStage();
        }

        if (stageToSend == null || stageToSend.trim().isEmpty()) {
            SnackbarHelper.showTopCenter(
                    this,
                    "Unable to determine stage for this product",
                    false
            );
            return;
        }

        final String finalStageToSend = stageToSend;

        String existingRemark = failedRemarks == null || failedRemarks.getText() == null
                ? ""
                : failedRemarks.getText().toString().trim();

        if (existingRemark.equals("-")) existingRemark = "";

        final android.widget.EditText input = new android.widget.EditText(this);
        input.setSingleLine(false);
        input.setMaxLines(4);
        input.setLines(3);
        input.setHint("Enter remark (optional)");
        input.setText(existingRemark);
        input.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        );

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Update for Rework")
                .setView(input)
                .setPositiveButton("Update", (dialog, which) -> {
                    String remark = input.getText() == null
                            ? ""
                            : input.getText().toString().trim();

                    if (remark.length() > 250) {
                        remark = remark.substring(0, 250);
                    }

                    if (ivFailedCardRework != null) {
                        ivFailedCardRework.setEnabled(false);
                    }

                    if (scanStatusText != null) {
                        scanStatusText.setText("Updating status to REWORK...");
                        scanStatusText.setVisibility(View.VISIBLE);
                    }

                    List<String> emptyDefects = new ArrayList<>();

                    updateProductStageWithPayload(
                            lastScannedTagId,
                            finalStageToSend,
                            "REWORK",
                            emptyDefects,
                            remark,
                            true
                    );

                    mainHandler.postDelayed(() -> {
                        if (ivFailedCardRework != null
                                && isReworkEligibleProduct(selectedProduct)
                                && !ivFailedCardRework.isEnabled()) {
                            ivFailedCardRework.setEnabled(true);
                        }
                    }, 8000);
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                })
                .show();
    }

    private boolean syncRfidPowerBeforeScan() {
        if (mDevice == null) {
            Log.e("RFID_POWER", "mDevice is null in syncRfidPowerBeforeScan");
            return false;
        }

        try {
            if (!mDevice.open()) {
                Log.e("RFID_POWER", "Failed to open UHF device in syncRfidPowerBeforeScan");
                return false;
            }

            int savedPower = PrefHelper.getRfidPower(this);
            int devicePower = mDevice.getPower();

            Log.d("RFID_POWER", "Device power = " + devicePower + " | Saved power = " + savedPower);

            if (devicePower != savedPower) {
                Log.i("RFID_POWER", "Power mismatch detected. Attempting to set device to saved power: " + savedPower);

                boolean setOk = false;

                try {
                    setOk = mDevice.setPower(savedPower);
                } catch (Throwable t) {
                    try {
                        java.lang.reflect.Method m = mDevice.getClass().getMethod("setPower", int.class);
                        m.invoke(mDevice, savedPower);
                        setOk = true;
                    } catch (Exception ex) {
                        Log.w("RFID_POWER", "Reflection setPower failed: " + ex.getMessage());
                        setOk = false;
                    }
                }

                int newDevicePower = mDevice.getPower();

                Log.d("RFID_POWER", "After set attempt, device power = " + newDevicePower + " | setOk=" + setOk);

                if (setOk && newDevicePower == savedPower) {
                    PrefHelper.saveRfidPower(this, savedPower);
                    Log.i("RFID_POWER", "Power synced to saved value: " + savedPower);
                } else {
                    PrefHelper.saveRfidPower(this, newDevicePower);
                    Log.w("RFID_POWER", "Could not apply saved power. Persisting actual device power: " + newDevicePower);
                }

            } else {
                PrefHelper.saveRfidPower(this, devicePower);
                Log.d("RFID_POWER", "Device power already matches saved power: " + devicePower);
            }

            return true;

        } catch (Exception e) {
            Log.e("RFID_POWER", "Exception in syncRfidPowerBeforeScan: " + e.getMessage(), e);
            return false;
        }
    }
}
