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
import android.os.Build;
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
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.textview.MaterialTextView;
import com.seuic.uhf.EPC;
import com.seuic.uhf.UHFService;
import com.sleepcompany.rfidapp.adapter.ProductSelectAdapter;
import com.sleepcompany.rfidapp.databinding.ActivityReprocessBinding;
import com.sleepcompany.rfidapp.model.BondingProductModel;
import com.sleepcompany.rfidapp.model.StagesStatusRequest;
import com.sleepcompany.rfidapp.model.UpdateReprocessProductRequest;
import com.sleepcompany.rfidapp.network.ApiClient;
import com.sleepcompany.rfidapp.network.ApiService;
import com.sleepcompany.rfidapp.network.BondingProduct;
import com.sleepcompany.rfidapp.network.BondingProductsRequest;
import com.sleepcompany.rfidapp.network.BondingResponse;
import com.sleepcompany.rfidapp.network.ReprocessLocationsResponse;
import com.sleepcompany.rfidapp.network.ReprocessProductResponse;
import com.sleepcompany.rfidapp.network.ReprocessTagResponse;
import com.sleepcompany.rfidapp.network.StagesStatusResponse;
import com.sleepcompany.rfidapp.util.LastCodeValidator;
import com.sleepcompany.rfidapp.util.PrefHelper;
import com.sleepcompany.rfidapp.util.PrinterManager;
import com.sleepcompany.rfidapp.util.SnackbarHelper;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * ReprocessActivity - packaging -> reprocess (status=RETURN).
 * Online-only version: all product, stage, model and update data comes from the backend API.
 */
public class ReprocessActivity extends AppCompatActivity {


    private ActivityReprocessBinding binding;
    private UHFService mDevice;

    private MaterialButton updateStageBtn;
    private CircularProgressIndicator scanProgress;
    private MaterialTextView scanStatusText;
    private MaterialCardView emptyScanState;

    private MaterialTextView qaCode;
    private MaterialTextView lastCode;
    private ImageButton ivEditLastCode;
    private ImageButton ivEditQaCode;

    private TextInputLayout qaEditLayout;
    private TextInputEditText etQaEdit;

    private TextInputLayout lastCodeEditLayout;
    private TextInputEditText etLastCodeEdit;
    private LinearLayout qaEditButtons;
    private MaterialButton btnSaveQa, btnCancelQa, btnCancelLastCodeEdit;

    private LinearLayout lastCodeEditButtons;
    private MaterialButton btnSaveLastCode, btnCancelLastCode;

    private MaterialTextView scannedProduct;
    private MaterialTextView scannedProductSKU;

    private ImageButton ivEditProductSKU;
    private TextInputLayout productSkuEditLayout;
    private TextInputEditText etProductSkuEdit;
    private LinearLayout productSkuEditButtons;
    private MaterialButton btnSaveSku, btnCancelSkuEdit;

    // Actual Foam Size is display-only in ReprocessActivity.
    private MaterialTextView scannedActualFoamSize;

    private AutoCompleteTextView scannedStage, scannedQcStatus;
    private MaterialTextView scannedSize;
    private MaterialTextView scannedStatus;
    private MaterialTextView selectedModel;
    private MaterialCardView scanResultCard;

    // Reprocess plant / transfer UI.
    private MaterialTextView sourcePlantText;
    private MaterialTextView defaultDestinationPlantText;
    private MaterialTextView transferModeText;
    private MaterialTextView transferHintText;
    private TextInputLayout destinationPlantLayout;
    private AutoCompleteTextView destinationPlantDropdown;
    private MaterialButton btnChangeDestination;

    private TextInputEditText etRemarks;
    private LinearLayout llDefectsContainer;
    private MaterialCardView defectsCard;
    private ImageButton ivCardClear;
    private ImageButton ivCardPrint;

    private boolean isScanning = false;
    private Thread scanThread;
    private long scanSessionId = 0L;
    private boolean isSavingUpdate = false;

    private BondingProductModel selectedProduct;

    /**
     * Dedicated Reprocess lookup product.
     *
     * This carries source/destination/eligibility fields without changing
     * the shared BondingProductModel used elsewhere in the app.
     */
    private ReprocessProductResponse.ReprocessProduct selectedReprocessProduct;

    private String lastScannedTagId;

    // Reprocess destination state.
    private final List<ReprocessLocationsResponse.LocationItem> reprocessLocations = new ArrayList<>();
    private ArrayAdapter<ReprocessLocationsResponse.LocationItem> destinationPlantAdapter;

    private Long sourceLocationId = null;
    private String sourceLocationName = null;

    private Long defaultDestinationLocationId = null;
    private String defaultDestinationLocationName = null;

    private Long selectedDestinationLocationId = null;
    private String selectedDestinationLocationName = null;

    /**
     * Used when the RFID lookup finishes before the locations API.
     */
    private Long preferredDestinationLocationId = null;

    private boolean isLoadingLocations = false;

    private Map<String, String> lastStagesMap = null;
    private Map<String, String> lastStatusMap = null;
    private Map<String, List<Map<String, String>>> lastDefectsMap = new HashMap<>();

    private static final int[] HARDWARE_KEYS = {142, KeyEvent.KEYCODE_F1, KeyEvent.KEYCODE_F2};

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private BluetoothAdapter btAdapter;


    private final static int REQUEST_BT_ENABLE = 0;
    private final static int REQUEST_BT_ADDR = 1;
    private boolean mBtOpenSilent = true;

    private PrinterManager printerManager;

    private ImageButton ivEditProduct;
    private TextInputLayout productEditLayout;
    private TextInputEditText etProductNameEdit;
    private LinearLayout productEditButtons;
    private MaterialButton btnSaveProduct, btnCancelProductEdit;

    private ImageButton ivEditProductSize;
    private TextInputLayout productSizeEditLayout;
    private TextInputEditText etProductSizeEdit;
    private LinearLayout productSizeEditButtons;
    private MaterialButton btnSaveSize, btnCancelSizeEdit;

    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private List<String> lastAllowedStageKeys = new ArrayList<>();

    private String pendingProductName = null;
    private String pendingSku = null;
    private String pendingQa = null;
    private String pendingLastCode = null;
    private String pendingSize = null;
    private String pendingModel = null;
    private Long pendingBondingProductId = null;

    // Destination plant for which the pending Bonding Plan model was loaded.
    // This prevents an old model from being submitted after destination changes.
    private Long pendingBondingProductLocationId = null;

    private boolean hasPendingEdits = false;
    private boolean isModelSelectionInProgress = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityReprocessBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupToolbar();
        initializeViews();
        setupDropdowns();
        setupClickListeners();

        // Load active Reprocess destination plants.
        // This is read-only and does not transfer any mattress.
        loadReprocessLocations(null);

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
                Toast.makeText(ReprocessActivity.this, "Printer connected: " + deviceInfo, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onPrinterDisconnected() {
                Toast.makeText(ReprocessActivity.this, "Printer disconnected", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onPrintSuccess() {
                Toast.makeText(ReprocessActivity.this, "Print succeeded", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onPrintError(@NonNull String error) {
                Toast.makeText(ReprocessActivity.this, "Print error: " + error, Toast.LENGTH_LONG).show();
            }
        });

        openBuletooth();
        autoConnectSavedPrinterIfNeeded();
    }

    /**
     * This screen has its own toolbar instead of extending BaseDrawerActivity.
     * All reprocess validation and updates are handled online by the backend API.
     */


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
            if (hasBluetoothConnectPermission()) {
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
                mainHandler.post(() -> Toast.makeText(ReprocessActivity.this, "Auto connect failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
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
            Toast.makeText(this, "Bluetooth Opening", Toast.LENGTH_SHORT).show();
            if (!mBtOpenSilent) {
                Intent mIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
                startActivityForResult(mIntent, REQUEST_BT_ENABLE);
            } else {
                if (!hasBluetoothConnectPermission()) {
                    Toast.makeText(
                            this,
                            "Bluetooth permission is required",
                            Toast.LENGTH_SHORT
                    ).show();
                    return;
                }
                btAdapter.enable();
                Toast.makeText(this, "Bluetooth Open", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "Bluetooth Open", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean hasBluetoothConnectPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED;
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
            getSupportActionBar().setTitle("Reprocess Mattress");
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
        scanProgress = binding.scanProgress;
        scanStatusText = binding.scanStatusText;
        emptyScanState = binding.emptyScanState;
        scanResultCard = binding.scanResultCard;

        updateStageBtn.setEnabled(false);

        qaCode = binding.qaCode;
        lastCode = binding.lastCode;
        ivEditLastCode = binding.ivEditLastCode;
        ivEditQaCode = binding.ivEditQaCode;
        qaEditLayout = binding.qaEditLayout;
        etQaEdit = binding.etQaEdit;
        qaEditButtons = binding.qaEditButtons;
        btnSaveQa = binding.btnSaveQa;
        btnCancelQa = binding.btnCancelQa;

        lastCodeEditLayout = binding.lastCodeEditLayout;
        etLastCodeEdit = binding.etLastCodeEdit;
        lastCodeEditButtons = binding.lastEditButtons;
        btnSaveLastCode = binding.btnSaveLastCode;
        btnCancelLastCode = binding.btnCancelLastCode;

        etLastCodeEdit.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(5)
        });

        etLastCodeEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (s == null) return;

                String upper = s.toString().toUpperCase();
                if (!upper.equals(s.toString())) {
                    int pos = etLastCodeEdit.getSelectionStart();
                    etLastCodeEdit.removeTextChangedListener(this);
                    etLastCodeEdit.setText(upper);
                    etLastCodeEdit.setSelection(Math.min(upper.length(), Math.max(pos, 0)));
                    etLastCodeEdit.addTextChangedListener(this);
                }
            }
        });

        qaEditLayout.setVisibility(View.GONE);
        qaEditButtons.setVisibility(View.GONE);
        lastCodeEditLayout.setVisibility(View.GONE);
        lastCodeEditButtons.setVisibility(View.GONE);

        if (btnSaveQa != null) {
            btnSaveQa.setVisibility(View.VISIBLE);
            btnSaveQa.setEnabled(true);
            btnSaveQa.setOnClickListener(v -> commitQaEditLocally());
        }

        if (btnSaveLastCode != null) {
            btnSaveLastCode.setVisibility(View.VISIBLE);
            btnSaveLastCode.setEnabled(true);
            btnSaveLastCode.setOnClickListener(v -> commitLastCodeEditLocally());
        }

        scannedProduct = binding.scannedProduct;
        ivEditProduct = binding.ivEditProduct;

        productEditLayout = binding.productEditLayout;
        etProductNameEdit = binding.etProductNameEdit;
        productEditButtons = binding.productEditButtons;
        btnSaveProduct = binding.btnSaveProduct;
        btnCancelProductEdit = binding.btnCancelProductEdit;

        productEditLayout.setVisibility(View.GONE);
        productEditButtons.setVisibility(View.GONE);

        if (btnSaveProduct != null) {
            btnSaveProduct.setVisibility(View.VISIBLE);
            btnSaveProduct.setEnabled(true);
            btnSaveProduct.setOnClickListener(v -> commitProductEditLocally());
        }

        scannedProductSKU = binding.scannedProductSKU;
        ivEditProductSKU = binding.ivEditProductSKU;

        productSkuEditLayout = binding.productSkuEditLayout;
        etProductSkuEdit = binding.etProductSkuEdit;
        productSkuEditButtons = binding.productSkuEditButtons;
        btnSaveSku = binding.btnSaveSku;
        btnCancelSkuEdit = binding.btnCancelSkuEdit;

        productSkuEditLayout.setVisibility(View.GONE);
        productSkuEditButtons.setVisibility(View.GONE);

        if (btnSaveSku != null) {
            btnSaveSku.setVisibility(View.VISIBLE);
            btnSaveSku.setEnabled(true);
            btnSaveSku.setOnClickListener(v -> commitSkuEditLocally());
        }

        scannedActualFoamSize = binding.scannedActualFoamSize;

        scannedSize = binding.scannedProductSize;
        ivEditProductSize = binding.ivEditProductSize;

        productSizeEditLayout = binding.productSizeEditLayout;
        etProductSizeEdit = binding.etProductSizeEdit;
        productSizeEditButtons = binding.productSizeEditButtons;
        btnSaveSize = binding.btnSaveSize;
        btnCancelSizeEdit = binding.btnCancelSizeEdit;

        productSizeEditLayout.setVisibility(View.GONE);
        productSizeEditButtons.setVisibility(View.GONE);

        if (btnSaveSize != null) {
            btnSaveSize.setVisibility(View.VISIBLE);
            btnSaveSize.setEnabled(true);
            btnSaveSize.setOnClickListener(v -> commitSizeEditLocally());
        }

        scannedStage = binding.scannedStage;
        scannedQcStatus = binding.scannedQcStatus;
        scannedStage.setInputType(InputType.TYPE_NULL);
        scannedQcStatus.setInputType(InputType.TYPE_NULL);

        scannedStatus = binding.scannedStatus;
        selectedModel = binding.selectedModel;

        // New Reprocess plant / transfer section.
        sourcePlantText = binding.sourcePlantText;
        defaultDestinationPlantText = binding.defaultDestinationPlantText;
        transferModeText = binding.transferModeText;
        transferHintText = binding.transferHintText;
        destinationPlantLayout = binding.destinationPlantLayout;
        destinationPlantDropdown = binding.destinationPlantDropdown;
        btnChangeDestination = binding.btnChangeDestination;

        destinationPlantDropdown.setInputType(InputType.TYPE_NULL);
        destinationPlantDropdown.setFocusable(true);
        destinationPlantDropdown.setFocusableInTouchMode(true);
        destinationPlantDropdown.setClickable(true);
        destinationPlantDropdown.setCursorVisible(false);
        destinationPlantDropdown.setEnabled(false);

        if (btnChangeDestination != null) {
            btnChangeDestination.setEnabled(false);
            btnChangeDestination.setAlpha(0.55f);
        }

        if (sourcePlantText != null) sourcePlantText.setText("-");
        if (defaultDestinationPlantText != null) defaultDestinationPlantText.setText("-");
        if (transferModeText != null) transferModeText.setText("Select a destination plant");

        etRemarks = binding.etRemarks;

        llDefectsContainer = binding.llDefectsContainer;
        defectsCard = binding.defectsCard;
        ivCardClear = binding.ivCardClear;
        ivCardPrint = binding.ivCardPrint;

        defectsCard.setVisibility(View.GONE);
        ivCardClear.setVisibility(View.GONE);
        ivCardPrint.setVisibility(View.GONE);

        ivEditQaCode.setOnClickListener(v -> {
            if (ensureModelSelectedBeforeEdit()) return;
            String current = qaCode.getText() == null ? "" : qaCode.getText().toString();
            etQaEdit.setText(current.equals("-") ? "" : current);
            qaEditLayout.setVisibility(View.VISIBLE);
            qaEditButtons.setVisibility(View.VISIBLE);
            etQaEdit.requestFocus();
            showKeyboard(etQaEdit);
        });

        ivEditLastCode.setOnClickListener(v -> {
            if (ensureModelSelectedBeforeEdit()) return;
            String current = lastCode.getText() == null ? "" : lastCode.getText().toString();
            etLastCodeEdit.setText(current.equals("-") ? "" : current);
            lastCodeEditLayout.setVisibility(View.VISIBLE);
            lastCodeEditButtons.setVisibility(View.VISIBLE);
            etLastCodeEdit.requestFocus();
            showKeyboard(etLastCodeEdit);
        });

        btnCancelQa.setOnClickListener(v -> {
            qaEditLayout.setVisibility(View.GONE);
            qaEditButtons.setVisibility(View.GONE);
            etQaEdit.setText("");
            hideKeyboard(etQaEdit);
        });

        btnCancelLastCode.setOnClickListener(v -> {
            lastCodeEditLayout.setVisibility(View.GONE);
            lastCodeEditButtons.setVisibility(View.GONE);
            etLastCodeEdit.setText("");
            hideKeyboard(etLastCodeEdit);
        });

        etQaEdit.setOnEditorActionListener((v, actionId, event) -> {
            commitQaEditLocally();
            return true;
        });

        etLastCodeEdit.setOnEditorActionListener((v, actionId, event) -> {
            commitLastCodeEditLocally();
            return true;
        });
    }

    private void setupDropdowns() {
        // Reprocess has one target transition only:
        // Packaging / PASS -> Reprocess / RETURN.
        ArrayAdapter<String> stageAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_dropdown_item_1line,
                new String[]{"Reprocess"}
        );
        scannedStage.setAdapter(stageAdapter);
        scannedStage.setThreshold(0);

        ArrayAdapter<String> statusAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_dropdown_item_1line,
                new String[]{"RETURN"}
        );
        scannedQcStatus.setAdapter(statusAdapter);
        scannedQcStatus.setThreshold(0);

        // Destination plant list is populated by getReprocessLocations().
        destinationPlantAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_dropdown_item_1line,
                reprocessLocations
        );
        destinationPlantDropdown.setAdapter(destinationPlantAdapter);
        destinationPlantDropdown.setThreshold(0);
    }

    private void setupClickListeners() {
        updateStageBtn.setOnClickListener(v -> onUpdateClicked());

        if (btnChangeDestination != null) {
            btnChangeDestination.setOnClickListener(v -> showDestinationPlantDialog());
        }

        scannedStage.setOnItemClickListener((parent, view, position, id) -> {
            handleStageSelectionForDefects();
            evaluateUpdateButtonState();
        });

        scannedQcStatus.setOnItemClickListener((parent, view, position, id) ->
                evaluateUpdateButtonState()
        );

        destinationPlantDropdown.setOnItemClickListener((parent, view, position, id) -> {
            Object item = parent.getItemAtPosition(position);

            if (item instanceof ReprocessLocationsResponse.LocationItem) {
                setDestinationSelection(
                        (ReprocessLocationsResponse.LocationItem) item,
                        true
                );
            }
        });

        // Model selection is now an explicit, easy-to-discover action.
        if (selectedModel != null) {
            selectedModel.setOnClickListener(v -> {
                if (selectedProduct == null || !isEligibleForReprocess(selectedProduct)) {
                    SnackbarHelper.showTopCenter(
                            ReprocessActivity.this,
                            "Scan an eligible Packaging / PASS mattress first.",
                            false
                    );
                    return;
                }

                if (selectedDestinationLocationId == null || selectedDestinationLocationId <= 0) {
                    SnackbarHelper.showTopCenter(
                            ReprocessActivity.this,
                            "Select a destination plant first.",
                            false
                    );
                    return;
                }

                showModelSelectDialog();
            });
        }

        setupProductEditorListeners();

        ivCardPrint.setOnClickListener(v -> {
            if (printerManager != null && printerManager.isConnected()) {
                showConfirmPrintDialog(selectedProduct);
            } else {
                Log.d("PRINTER", "Printer not connected");
                Toast.makeText(this, "Printer not connected", Toast.LENGTH_SHORT).show();
            }
        });

        ivCardClear.setOnClickListener(v -> {
            stopRFIDScan();
            clearUI();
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

        destinationPlantDropdown.setOnClickListener(v -> showDestinationPlantDropdown());

        destinationPlantDropdown.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP
                    && destinationPlantDropdown.isEnabled()
                    && !isFinishing()
                    && !isDestroyed()) {

                showDestinationPlantDropdown();
                return true;
            }
            return false;
        });

        if (destinationPlantLayout != null) {
            destinationPlantLayout.setEndIconOnClickListener(v -> showDestinationPlantDropdown());
        }
    }

    private void setupProductEditorListeners() {

        if (ivEditProduct != null) {
            ivEditProduct.setOnClickListener(v -> {
                if (ensureModelSelectedBeforeEdit()) return;

                closeAllInlineEditors();

                String current = scannedProduct == null ? "" : scannedProduct.getText().toString();
                etProductNameEdit.setText(current.equals("-") ? "" : current);

                productEditLayout.setVisibility(View.VISIBLE);
                productEditButtons.setVisibility(View.VISIBLE);
                etProductNameEdit.requestFocus();
                showKeyboard(etProductNameEdit);
            });
        }

        if (btnCancelProductEdit != null) {
            btnCancelProductEdit.setOnClickListener(v -> hideProductEditor());
        }

        etProductNameEdit.setOnEditorActionListener((v, actionId, event) -> {
            commitProductEditLocally();
            return true;
        });

        if (btnSaveProduct != null) {
            btnSaveProduct.setOnClickListener(v -> commitProductEditLocally());
        }

        if (ivEditProductSKU != null) {
            ivEditProductSKU.setOnClickListener(v -> {
                if (ensureModelSelectedBeforeEdit()) return;

                closeAllInlineEditors();

                String currentSku = scannedProductSKU == null ? "" : scannedProductSKU.getText().toString();
                etProductSkuEdit.setText(currentSku.equals("-") ? "" : currentSku);

                productSkuEditLayout.setVisibility(View.VISIBLE);
                productSkuEditButtons.setVisibility(View.VISIBLE);
                etProductSkuEdit.requestFocus();
                showKeyboard(etProductSkuEdit);
            });
        }

        if (btnCancelSkuEdit != null) {
            btnCancelSkuEdit.setOnClickListener(v -> {
                productSkuEditLayout.setVisibility(View.GONE);
                productSkuEditButtons.setVisibility(View.GONE);
                etProductSkuEdit.setText("");
                hideKeyboard(etProductSkuEdit);
            });
        }

        etProductSkuEdit.setOnEditorActionListener((v, actionId, event) -> {
            commitSkuEditLocally();
            return true;
        });

        if (btnSaveSku != null) {
            btnSaveSku.setOnClickListener(v -> commitSkuEditLocally());
        }

        if (ivEditProductSize != null) {
            ivEditProductSize.setOnClickListener(v -> {
                if (ensureModelSelectedBeforeEdit()) return;

                closeAllInlineEditors();

                String currentSize = scannedSize == null ? "" : scannedSize.getText().toString();
                etProductSizeEdit.setText(currentSize.equals("-") ? "" : currentSize);

                productSizeEditLayout.setVisibility(View.VISIBLE);
                productSizeEditButtons.setVisibility(View.VISIBLE);
                etProductSizeEdit.requestFocus();
                showKeyboard(etProductSizeEdit);
            });
        }

        if (btnCancelSizeEdit != null) {
            btnCancelSizeEdit.setOnClickListener(v -> {
                productSizeEditLayout.setVisibility(View.GONE);
                productSizeEditButtons.setVisibility(View.GONE);
                etProductSizeEdit.setText("");
                hideKeyboard(etProductSizeEdit);
            });
        }

        etProductSizeEdit.setOnEditorActionListener((v, actionId, event) -> {
            commitSizeEditLocally();
            return true;
        });

        if (btnSaveSize != null) {
            btnSaveSize.setOnClickListener(v -> commitSizeEditLocally());
        }
    }

    private void closeAllInlineEditors() {
        if (productEditLayout != null) productEditLayout.setVisibility(View.GONE);
        if (productEditButtons != null) productEditButtons.setVisibility(View.GONE);

        if (productSkuEditLayout != null) productSkuEditLayout.setVisibility(View.GONE);
        if (productSkuEditButtons != null) productSkuEditButtons.setVisibility(View.GONE);


        if (productSizeEditLayout != null) productSizeEditLayout.setVisibility(View.GONE);
        if (productSizeEditButtons != null) productSizeEditButtons.setVisibility(View.GONE);

        if (qaEditLayout != null) qaEditLayout.setVisibility(View.GONE);
        if (qaEditButtons != null) qaEditButtons.setVisibility(View.GONE);

        hideKeyboard(etProductNameEdit);
        hideKeyboard(etProductSkuEdit);
        hideKeyboard(etProductSizeEdit);
        hideKeyboard(etQaEdit);
    }

    private void startRFIDScan() {
        if (isScanning) {
            return;
        }

        if (mDevice == null) {
            Toast.makeText(this, "UHF device not available", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!syncRfidPowerBeforeScan()) {
            Toast.makeText(this, "Unable to start RFID scanner", Toast.LENGTH_SHORT).show();
            return;
        }

        final long currentScanSession = ++scanSessionId;
        isScanning = true;
        updateScanUI(true);

        scanThread = new Thread(() -> {
            while (isScanning && currentScanSession == scanSessionId) {
                try {
                    EPC epc = new EPC();
                    if (mDevice != null && mDevice.inventoryOnce(epc, 150)) {
                        String tagId = epc.getId();
                        if (tagId != null && !tagId.isEmpty()) {
                            runOnUiThread(() -> {
                                if (!isScanning || currentScanSession != scanSessionId) {
                                    return;
                                }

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
            if (isScanning && currentScanSession == scanSessionId) {
                Log.d("RFID_SCAN", "Auto-stop: Timeout reached");
                stopRFIDScan();
                Toast.makeText(ReprocessActivity.this, "Scan timeout (4 seconds)", Toast.LENGTH_SHORT).show();
            }
        }, 4000);

        autoConnectSavedPrinterIfNeeded();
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
        scanSessionId++;
        isScanning = false;
        if (scanThread != null) {
            scanThread.interrupt();
            scanThread = null;
        }
        updateScanUI(false);
    }

    private void updateScanUI(boolean scanning) {
        if (scanning) {
            hideEmptyScanState();

            scanProgress.setVisibility(View.VISIBLE);
            scanStatusText.setText("Scanning...");
            scanStatusText.setVisibility(View.VISIBLE);

            scanResultCard.setVisibility(View.GONE);
            ivCardPrint.setVisibility(View.GONE);
            ivCardClear.setVisibility(View.GONE);
            defectsCard.setVisibility(View.GONE);
        } else {
            scanProgress.setVisibility(View.GONE);
            scanStatusText.setVisibility(View.GONE);

            if (scanResultCard == null || scanResultCard.getVisibility() != View.VISIBLE) {
                showEmptyScanState();
            }
        }
    }


    // =========================================================
    // REPROCESS LOCATION / TRANSFER
    // =========================================================

    private void loadReprocessLocations(@Nullable Long preferredLocationId) {
        if (isLoadingLocations) {
            if (preferredLocationId != null) {
                preferredDestinationLocationId = preferredLocationId;
            }
            return;
        }

        if (preferredLocationId != null) {
            preferredDestinationLocationId = preferredLocationId;
        }

        isLoadingLocations = true;

        if (destinationPlantLayout != null) {
            destinationPlantLayout.setError(null);
            destinationPlantLayout.setHelperText("Loading active destination plants...");
        }

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);

        apiService.getReprocessLocations()
                .enqueue(new Callback<ReprocessLocationsResponse>() {
                    @Override
                    public void onResponse(
                            Call<ReprocessLocationsResponse> call,
                            Response<ReprocessLocationsResponse> response
                    ) {
                        isLoadingLocations = false;

                        if (isFinishing() || isDestroyed()) return;

                        ReprocessLocationsResponse body = response.body();

                        if (response.isSuccessful()
                                && body != null
                                && body.isSuccess()) {

                            applyReprocessLocations(body);
                            return;
                        }

                        String message =
                                body != null
                                        && body.getMessage() != null
                                        && !body.getMessage().trim().isEmpty()
                                        ? body.getMessage().trim()
                                        : "Unable to load destination plants.";

                        handleLocationsLoadFailure(message);
                    }

                    @Override
                    public void onFailure(
                            Call<ReprocessLocationsResponse> call,
                            Throwable t
                    ) {
                        isLoadingLocations = false;

                        if (isFinishing() || isDestroyed()) return;

                        Log.e("API_ERROR", "Reprocess locations API failed", t);

                        handleLocationsLoadFailure(
                                "Unable to load destination plants. Check your internet connection."
                        );
                    }
                });
    }

    private void applyReprocessLocations(@NonNull ReprocessLocationsResponse response) {
        Long previouslySelectedLocationId = selectedDestinationLocationId;

        reprocessLocations.clear();

        if (response.getLocations() != null) {
            for (ReprocessLocationsResponse.LocationItem item : response.getLocations()) {

                if (item == null
                        || item.getLocationId() == null
                        || item.getLocationId() <= 0) {
                    continue;
                }

                // Backend already returns only active locations (status = 1).
                // Do not validate "Active" text on Android.
                reprocessLocations.add(item);
            }
        }

        defaultDestinationLocationId = response.getDefaultLocationId();
        defaultDestinationLocationName = response.getDefaultLocationName();

        // Never keep a default that is not actually in the selectable location list.
        if (!isDestinationAvailable(defaultDestinationLocationId)) {
            if (!reprocessLocations.isEmpty()) {
                ReprocessLocationsResponse.LocationItem fallback =
                        reprocessLocations.get(0);

                defaultDestinationLocationId = fallback.getLocationId();
                defaultDestinationLocationName = fallback.getLocationName();

            } else {
                defaultDestinationLocationId = null;
                defaultDestinationLocationName = null;
            }
        }

        if (destinationPlantAdapter == null) {
            destinationPlantAdapter = new ArrayAdapter<>(
                    this,
                    android.R.layout.simple_dropdown_item_1line,
                    reprocessLocations
            );

            destinationPlantDropdown.setAdapter(destinationPlantAdapter);

        } else {
            destinationPlantAdapter.notifyDataSetChanged();
        }

        if (defaultDestinationPlantText != null) {
            defaultDestinationPlantText.setText(
                    valueOrDash(defaultDestinationLocationName)
            );
        }

        if (destinationPlantLayout != null) {
            destinationPlantLayout.setError(null);

            destinationPlantLayout.setHelperText(
                    reprocessLocations.isEmpty()
                            ? "No active destination plants are available."
                            : "Tap to choose where the new Reprocess cycle will continue."
            );
        }

        boolean selected = false;

        // 1. Product lookup preferred destination, if available.
        if (preferredDestinationLocationId != null) {
            selected = selectDestinationById(
                    preferredDestinationLocationId,
                    false
            );

            if (selected) {
                preferredDestinationLocationId = null;
            }
        }

        // 2. Preserve currently selected destination if still available.
        if (!selected && previouslySelectedLocationId != null) {
            selected = selectDestinationById(
                    previouslySelectedLocationId,
                    false
            );
        }

        // 3. Use backend default destination.
        if (!selected && defaultDestinationLocationId != null) {
            selected = selectDestinationById(
                    defaultDestinationLocationId,
                    false
            );
        }

        // 4. Final safe fallback to first available location.
        if (!selected && !reprocessLocations.isEmpty()) {
            setDestinationSelection(
                    reprocessLocations.get(0),
                    false
            );

            selected = true;
        }

        // No valid destination available.
        if (!selected) {
            selectedDestinationLocationId = null;
            selectedDestinationLocationName = null;
            pendingBondingProductLocationId = null;

            if (destinationPlantDropdown != null) {
                destinationPlantDropdown.setText("", false);
            }

            if (defaultDestinationPlantText != null) {
                defaultDestinationPlantText.setText("-");
            }
        }

        if (btnChangeDestination != null) {
            boolean canChangeLocation = !reprocessLocations.isEmpty();
            btnChangeDestination.setEnabled(canChangeLocation);
            btnChangeDestination.setAlpha(canChangeLocation ? 1.0f : 0.55f);
        }

        applyReprocessEligibilityState();
        evaluateUpdateButtonState();
    }

    private void handleLocationsLoadFailure(String message) {
        if (destinationPlantLayout != null) {
            destinationPlantLayout.setError(null);

            if (selectedDestinationLocationId != null) {
                destinationPlantLayout.setHelperText(
                        "Plant list unavailable. Using backend default destination."
                );
            } else {
                destinationPlantLayout.setHelperText(message);
            }
        }

        if (destinationPlantDropdown != null) {
            destinationPlantDropdown.setEnabled(false);
        }

        if (btnChangeDestination != null) {
            btnChangeDestination.setEnabled(false);
            btnChangeDestination.setAlpha(0.55f);
        }

        evaluateUpdateButtonState();
    }

    private void applyReprocessPlantData(
            @NonNull ReprocessProductResponse.ReprocessProduct product
    ) {
        sourceLocationId = product.getSourceLocationId();
        sourceLocationName = product.getSourceLocationName();

        if (sourcePlantText != null) {
            sourcePlantText.setText(
                    buildLocationLabel(
                            product.getSourceLocationName()
                    )
            );
        }

        Long productDefaultId = product.getDefaultDestinationLocationId();
        String productDefaultName = product.getDefaultDestinationLocationName();

        /*
         * IMPORTANT:
         * The locations endpoint is authoritative for selectable destinations.
         * Product lookup may finish before it, so remember the preference but
         * do not blindly make a non-selectable ID the selected destination.
         */
        if (productDefaultId != null && productDefaultId > 0) {
            preferredDestinationLocationId = productDefaultId;
        }

        if (reprocessLocations.isEmpty()) {
            // Location list is still loading. Do not create a fake selection.
            if (defaultDestinationPlantText != null) {
                defaultDestinationPlantText.setText(
                        buildLocationLabel(
                                productDefaultName
                        )
                );
            }

            updateTransferSummary();
            evaluateUpdateButtonState();
            return;
        }

        // If product lookup default is in the Active list, it can become the default.
        if (isDestinationAvailable(productDefaultId)) {
            ReprocessLocationsResponse.LocationItem item = findDestinationById(productDefaultId);
            if (item != null) {
                defaultDestinationLocationId = item.getLocationId();
                defaultDestinationLocationName = item.getLocationName();
            }
        }

        // Keep a valid current selection; otherwise select a valid preference/default.
        if (!isDestinationAvailable(selectedDestinationLocationId)) {
            boolean selected = false;

            if (isDestinationAvailable(productDefaultId)) {
                selected = selectDestinationById(productDefaultId, false);
            }

            if (!selected && isDestinationAvailable(defaultDestinationLocationId)) {
                selected = selectDestinationById(defaultDestinationLocationId, false);
            }

            if (!selected && !reprocessLocations.isEmpty()) {
                setDestinationSelection(reprocessLocations.get(0), false);
            }
        }

        preferredDestinationLocationId = null;

        if (defaultDestinationPlantText != null) {
            defaultDestinationPlantText.setText(
                    valueOrDash(
                            selectedDestinationLocationName != null
                                    ? selectedDestinationLocationName
                                    : defaultDestinationLocationName
                    )
            );
        }

        updateTransferSummary();
        evaluateUpdateButtonState();
    }

    private boolean selectDestinationById(
            @Nullable Long locationId,
            boolean userInitiated
    ) {
        ReprocessLocationsResponse.LocationItem item = findDestinationById(locationId);

        if (item == null) {
            return false;
        }

        setDestinationSelection(item, userInitiated);
        return true;
    }

    @Nullable
    private ReprocessLocationsResponse.LocationItem findDestinationById(@Nullable Long locationId) {
        if (locationId == null || locationId <= 0) return null;

        for (ReprocessLocationsResponse.LocationItem item : reprocessLocations) {
            if (item == null || item.getLocationId() == null) continue;

            if (sameLocation(locationId, item.getLocationId())) {
                return item;
            }
        }

        return null;
    }

    private boolean isDestinationAvailable(@Nullable Long locationId) {
        return findDestinationById(locationId) != null;
    }

    private void showDestinationPlantDialog() {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        if (isLoadingLocations) {
            SnackbarHelper.showTopCenter(
                    this,
                    "Destination plants are still loading.",
                    false
            );
            return;
        }

        if (reprocessLocations.isEmpty()) {
            SnackbarHelper.showTopCenter(
                    this,
                    "No active destination plants are available.",
                    false
            );
            return;
        }

        String[] locationNames = new String[reprocessLocations.size()];
        int selectedIndex = -1;

        for (int i = 0; i < reprocessLocations.size(); i++) {
            ReprocessLocationsResponse.LocationItem item = reprocessLocations.get(i);

            locationNames[i] = valueOrFallback(
                    item == null ? null : item.getLocationName(),
                    "Plant"
            );

            if (item != null
                    && sameLocation(
                    selectedDestinationLocationId,
                    item.getLocationId()
            )) {
                selectedIndex = i;
            }
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle("Change Destination Plant")
                .setSingleChoiceItems(
                        locationNames,
                        selectedIndex,
                        (dialog, which) -> {
                            if (which < 0 || which >= reprocessLocations.size()) {
                                return;
                            }

                            ReprocessLocationsResponse.LocationItem location =
                                    reprocessLocations.get(which);

                            if (location == null
                                    || location.getLocationId() == null
                                    || location.getLocationId() <= 0) {
                                return;
                            }

                            setDestinationSelection(location, true);
                            dialog.dismiss();
                        }
                )
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showDestinationPlantDropdown() {
        if (destinationPlantDropdown == null
                || !destinationPlantDropdown.isEnabled()
                || reprocessLocations.isEmpty()
                || isFinishing()
                || isDestroyed()) {
            return;
        }

        // AutoCompleteTextView may filter its adapter using the currently
        // selected plant text. Clear the adapter filter first so the operator
        // always sees ALL Active destination plants, including when one is
        // already selected.
        if (destinationPlantAdapter != null) {
            destinationPlantAdapter.getFilter().filter(null, count ->
                    destinationPlantDropdown.post(() -> {
                        if (!isFinishing()
                                && !isDestroyed()
                                && destinationPlantDropdown.isEnabled()) {
                            destinationPlantDropdown.showDropDown();
                        }
                    })
            );
        } else {
            destinationPlantDropdown.showDropDown();
        }
    }


    private void setDestinationSelection(
            @NonNull ReprocessLocationsResponse.LocationItem location,
            boolean userInitiated
    ) {
        if (location.getLocationId() == null || location.getLocationId() <= 0) {
            return;
        }

        Long oldDestinationId = selectedDestinationLocationId;

        selectedDestinationLocationId = location.getLocationId();
        selectedDestinationLocationName = location.getLocationName();
        preferredDestinationLocationId = null;

        // The visible Destination Plant always reflects the CURRENT selection.
        if (defaultDestinationPlantText != null) {
            defaultDestinationPlantText.setText(
                    valueOrFallback(
                            selectedDestinationLocationName,
                            "Destination Plant"
                    )
            );
        }

        // Legacy hidden dropdown is kept only for existing binding compatibility.
        if (destinationPlantDropdown != null) {
            destinationPlantDropdown.setText(
                    valueOrFallback(location.getLocationName(), "Destination Plant"),
                    false
            );
        }

        if (destinationPlantLayout != null) {
            destinationPlantLayout.setError(null);
            destinationPlantLayout.setHelperText(
                    "Selected: "
                            + valueOrFallback(location.getLocationName(), "Destination plant")
                            + ". Tap to change."
            );
        }

        boolean destinationActuallyChanged =
                oldDestinationId != null
                        && !sameLocation(oldDestinationId, selectedDestinationLocationId);

        if (userInitiated
                && destinationActuallyChanged
                && selectedReprocessProduct != null) {

            resetDestinationDependentSelection();

            SnackbarHelper.showTopCenter(
                    this,
                    "Destination changed to "
                            + valueOrFallback(
                            selectedDestinationLocationName,
                            "selected plant"
                    )
                            + ". Select a model for this plant.",
                    true
            );
        }

        if (selectedModel != null
                && pendingBondingProductId == null
                && selectedProduct != null) {

            selectedModel.setText(buildSelectModelLabel());
        }

        updateTransferSummary();
        applyReprocessEligibilityState();
        evaluateUpdateButtonState();
    }

    /**
     * A Bonding Plan model belongs to one destination plant.
     * If destination changes, invalidate every field derived from the
     * previously selected plan and restore the scanned mattress values.
     */
    private void resetDestinationDependentSelection() {
        if (selectedReprocessProduct != null) {
            selectedProduct = toBondingProductModel(selectedReprocessProduct);
        }

        clearPendingProductEdits();
        closeAllInlineEditors();

        if (selectedProduct != null) {
            if (qaCode != null) qaCode.setText(valueOrDash(selectedProduct.getQAcode()));
            if (lastCode != null) lastCode.setText(valueOrDash(selectedProduct.getLastCode()));
            if (scannedProduct != null) {
                scannedProduct.setText(valueOrDash(selectedProduct.getProductName()));
            }
            if (scannedProductSKU != null) {
                scannedProductSKU.setText(valueOrDash(selectedProduct.getSku()));
            }
            if (scannedActualFoamSize != null) {
                scannedActualFoamSize.setText(
                        valueOrDash(selectedProduct.getActualFoamSize())
                );
            }
            if (scannedSize != null) {
                scannedSize.setText(valueOrDash(selectedProduct.getSize()));
            }
        }

        if (selectedModel != null) {
            selectedModel.setText(buildSelectModelLabel());
        }

        evaluateUpdateButtonState();
    }

    private void updateTransferSummary() {
        if (transferModeText == null || transferHintText == null) return;

        if (selectedProduct == null || sourceLocationId == null) {
            transferModeText.setText("Select a destination plant");
            transferHintText.setText(
                    "Changing the destination does not transfer the mattress. "
                            + "Transfer happens only after a successful Reprocess submission."
            );
            return;
        }

        if (selectedDestinationLocationId == null) {
            transferModeText.setText("Destination plant required");
            transferHintText.setText(
                    "Choose where the new Reprocess cycle should continue."
            );
            return;
        }

        String sourceName =
                valueOrFallback(sourceLocationName, "Current Plant");

        String destinationName =
                valueOrFallback(
                        selectedDestinationLocationName,
                        "Selected Plant"
                );

        if (sameLocation(sourceLocationId, selectedDestinationLocationId)) {
            transferModeText.setText("Same-plant Reprocess");
            transferHintText.setText(
                    "Mattress stays at "
                            + destinationName
                            + ". Ownership will not change."
            );
        } else {
            transferModeText.setText("Cross-plant Reprocess");
            transferHintText.setText(
                    "Mattress will move from "
                            + sourceName
                            + " to "
                            + destinationName
                            + " only after successful submission."
            );
        }
    }

    private String buildSelectModelLabel() {
        if (selectedDestinationLocationName != null
                && !selectedDestinationLocationName.trim().isEmpty()) {

            return "Select Model / QA for "
                    + selectedDestinationLocationName.trim();
        }

        return "Select Model / QA";
    }

    private BondingProductModel toBondingProductModel(
            @NonNull ReprocessProductResponse.ReprocessProduct source
    ) {
        BondingProductModel target = new BondingProductModel();

        if (source.getId() != null) {
            target.setId(String.valueOf(source.getId()));
        }

        target.setTagId(source.getTagId());
        target.setBondingPlanProductId(source.getBondingPlanProductId());
        target.setProductName(source.getProductName());
        target.setSku(source.getSku());
        target.setReferenceCode(source.getReferenceCode());
        target.setActualFoamSize(source.getActualFoamSize());
        target.setSize(source.getSize());
        target.setQAcode(source.getQaCode());
        target.setLastCode(source.getLastCode());

        if (source.getQuantity() != null) {
            target.setQuantity(source.getQuantity());
        }

        target.setStage(source.getLatestStage());
        target.setQcStatus(source.getLatestStatus());
        target.setLatestStage(source.getLatestStage());
        target.setLatestStatus(source.getLatestStatus());
        target.setLatestRemarks(source.getLatestRemarks());
        target.setLatestDefectsPoints(source.getLatestDefectsPoints());
        target.setCreatedAt(source.getCreatedAt());

        // Do not carry an old model into the new Reprocess cycle.
        // The operator must select a fresh model from the destination plant.
        target.setModel(null);

        return target;
    }

    private void clearPendingProductEdits() {
        pendingProductName = null;
        pendingSku = null;
        pendingQa = null;
        pendingLastCode = null;
        pendingSize = null;
        pendingModel = null;
        pendingBondingProductId = null;
        pendingBondingProductLocationId = null;
        hasPendingEdits = false;
    }

    private boolean sameLocation(@Nullable Long a, @Nullable Long b) {
        return a != null && b != null && a.longValue() == b.longValue();
    }

    private String buildLocationLabel(
            @Nullable String name
    ) {
        String safeName = name == null ? "" : name.trim();
        if (!safeName.isEmpty()) {
            return safeName;
        }
        if (!safeName.isEmpty()) return safeName;

        return "-";
    }

    private String valueOrDash(@Nullable String value) {
        return value == null || value.trim().isEmpty()
                ? "-"
                : value.trim();
    }

    private String valueOrFallback(
            @Nullable String value,
            @NonNull String fallback
    ) {
        return value == null || value.trim().isEmpty()
                ? fallback
                : value.trim();
    }

    private String locationNameFromResponse(
            @Nullable ReprocessTagResponse.LocationInfo location,
            @Nullable String fallback
    ) {
        if (location != null
                && location.getLocationName() != null
                && !location.getLocationName().trim().isEmpty()) {

            return location.getLocationName().trim();
        }

        return valueOrFallback(fallback, "destination plant");
    }


    private void checkProductWithAPI(String tagId) {

        hideEmptyScanState();

        if (scanStatusText != null) {
            scanStatusText.setText("Checking mattress...");
            scanStatusText.setVisibility(View.VISIBLE);
        }

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);

        // IMPORTANT:
        // Dedicated Reprocess lookup is global by RFID.
        // Normal getProductDetailsByTagId() remains plant-restricted.
        apiService.getReprocessProductDetailsByTagId(tagId)
                .enqueue(new Callback<ReprocessProductResponse>() {
                    @Override
                    public void onResponse(
                            Call<ReprocessProductResponse> call,
                            Response<ReprocessProductResponse> response
                    ) {
                        if (isFinishing() || isDestroyed()) return;

                        if (scanStatusText != null) {
                            scanStatusText.setVisibility(View.GONE);
                        }

                        ReprocessProductResponse body = response.body();

                        if (response.isSuccessful()
                                && body != null
                                && body.isSuccess()
                                && body.getProduct() != null) {

                            lastScannedTagId = tagId;
                            handleLoadedReprocessProduct(tagId, body.getProduct());
                            return;
                        }

                        String message =
                                body != null
                                        && body.getMessage() != null
                                        && !body.getMessage().trim().isEmpty()
                                        ? body.getMessage().trim()
                                        : "Mattress not found or not available for Reprocess.";

                        showNoProductFound(tagId);

                        SnackbarHelper.showTopCenter(
                                ReprocessActivity.this,
                                message,
                                false
                        );
                    }

                    @Override
                    public void onFailure(Call<ReprocessProductResponse> call, Throwable t) {
                        if (isFinishing() || isDestroyed()) return;

                        if (scanStatusText != null) {
                            scanStatusText.setVisibility(View.GONE);
                        }

                        Log.e("API_ERROR", "Failed to fetch Reprocess mattress", t);

                        SnackbarHelper.showTopCenter(
                                ReprocessActivity.this,
                                "Unable to connect to server. Please check your internet connection.",
                                false
                        );
                    }
                });
    }


    private void handleLoadedReprocessProduct(
            String tagId,
            ReprocessProductResponse.ReprocessProduct product
    ) {
        if (product == null) {
            showNoProductFound(tagId);
            return;
        }

        selectedReprocessProduct = product;
        selectedProduct = toBondingProductModel(product);
        lastScannedTagId = tagId;

        applyReprocessPlantData(product);
        displayProductDetails(tagId, selectedProduct);

        String latestStage = safeStage(product.getLatestStage());
        String latestStatus = safeStatus(product.getLatestStatus());

        if ("reprocess".equals(latestStage)
                && "RETURN".equals(latestStatus)) {

            SnackbarHelper.showTopCenter(
                    ReprocessActivity.this,
                    "This mattress is already in Reprocess / RETURN.",
                    false
            );

            applyReprocessEligibilityState();
            return;
        }

        if (!product.isEligibleForReprocess()) {
            SnackbarHelper.showTopCenter(
                    ReprocessActivity.this,
                    "Only a Packaging / PASS mattress can be moved to Reprocess.",
                    false
            );

            applyReprocessEligibilityState();
            return;
        }

        // Eligible mattress: make the next required action obvious.
        if (selectedModel != null) {
            selectedModel.setText(buildSelectModelLabel());
        }

        SnackbarHelper.showTopCenter(
                ReprocessActivity.this,
                "Mattress verified. Confirm destination and select a model.",
                true
        );
    }

    private void displayProductDetails(String tagId, BondingProductModel product) {
        if (product == null) return;

        hideEmptyScanState();

        selectedProduct = product;
        lastScannedTagId = tagId;

        if (qaCode != null) qaCode.setText(valueOrDash(product.getQAcode()));
        if (lastCode != null) lastCode.setText(valueOrDash(product.getLastCode()));
        if (scannedProduct != null) scannedProduct.setText(valueOrDash(product.getProductName()));
        if (scannedProductSKU != null) scannedProductSKU.setText(valueOrDash(product.getSku()));

        if (scannedActualFoamSize != null) {
            scannedActualFoamSize.setText(valueOrDash(product.getActualFoamSize()));
        }

        if (scannedSize != null) {
            scannedSize.setText(valueOrDash(product.getSize()));
        }

        // Show the current authoritative state in one compact line.
        if (scannedStatus != null) {
            String currentStage = displayStageFallback(product.getLatestStage());
            String currentStatus = safeStatus(product.getLatestStatus());

            if (!currentStage.isEmpty() && !currentStatus.isEmpty()) {
                scannedStatus.setText(currentStage + " / " + currentStatus);
            } else {
                scannedStatus.setText(
                        !currentStatus.isEmpty()
                                ? currentStatus
                                : (!currentStage.isEmpty() ? currentStage : "-")
                );
            }
        }

        // Reprocess has one target only. Preselect it for eligible mattresses
        // instead of forcing the operator to make two redundant selections.
        if (isEligibleForReprocess(product)) {
            if (scannedStage != null) scannedStage.setText("Reprocess", false);
            if (scannedQcStatus != null) scannedQcStatus.setText("RETURN", false);
        } else {
            if (scannedStage != null) {
                scannedStage.setText(displayStageFallback(product.getLatestStage()), false);
            }
            if (scannedQcStatus != null) {
                scannedQcStatus.setText(
                        product.getLatestStatus() == null
                                ? ""
                                : product.getLatestStatus().trim(),
                        false
                );
            }
        }

        if (selectedModel != null) {
            selectedModel.setText(buildSelectModelLabel());
        }

        applyLockingByStage(product.getLatestStage());
        updateProductEditIconsVisibility(product.getLatestStage());

        String qcStatus =
                product.getLatestStatus() == null
                        ? "PENDING"
                        : product.getLatestStatus();

        String remarks =
                product.getLatestRemarks() == null
                        ? ""
                        : product.getLatestRemarks();

        if (etRemarks != null) {
            etRemarks.setText(remarks);
            etRemarks.setEnabled(true);
        }

        fetchStagesAndStatuses(product.getLatestStage(), qcStatus, remarks);

        if (scanResultCard != null) scanResultCard.setVisibility(View.VISIBLE);
        if (ivCardPrint != null) ivCardPrint.setVisibility(View.VISIBLE);
        if (ivCardClear != null) ivCardClear.setVisibility(View.VISIBLE);

        clearPendingProductEdits();

        applyReprocessEligibilityState();
        evaluateUpdateButtonState();
    }

    private String safeStage(@Nullable String stage) {
        if (stage == null) return "";

        String normalized = stage.trim().toLowerCase();

        if ("packing".equals(normalized) || "pack".equals(normalized)) {
            return "packaging";
        }
        if ("tap".equals(normalized) || "tape".equals(normalized)) {
            return "tape_edge_qc";
        }
        if ("zip".equals(normalized)) {
            return "zip_cover_qc";
        }

        return normalized;
    }

    private String safeStatus(@Nullable String status) {
        return status == null ? "" : status.trim().toUpperCase();
    }

    private String displayStageFallback(@Nullable String stage) {
        String key = safeStage(stage);

        if (key.isEmpty()) return "";
        if ("packaging".equals(key)) return "Packaging";
        if ("reprocess".equals(key)) return "Reprocess";
        if ("bonding_qc".equals(key)) return "Bonding QC";
        if ("tape_edge_qc".equals(key)) return "Tape Edge QC";
        if ("zip_cover_qc".equals(key)) return "Zip Cover QC";

        return stage == null ? "" : stage.trim();
    }

    private boolean isEligibleForReprocess(@Nullable BondingProductModel product) {
        if (product == null) return false;

        // Dedicated backend flag is authoritative for the Reprocess lookup.
        if (selectedReprocessProduct != null) {
            return selectedReprocessProduct.isEligibleForReprocess();
        }

        // Safe fallback for any local/internal call.
        return "packaging".equals(safeStage(product.getLatestStage()))
                && "PASS".equals(safeStatus(product.getLatestStatus()));
    }

    private void applyReprocessEligibilityState() {
        boolean eligible = isEligibleForReprocess(selectedProduct);

        if (scannedStage != null) {
            scannedStage.setEnabled(eligible);
            scannedStage.setHint(eligible ? "Target Stage" : "Current Stage");
        }

        if (scannedQcStatus != null) {
            scannedQcStatus.setEnabled(eligible);
            scannedQcStatus.setHint(eligible ? "Target Status" : "Current Status");
        }

        if (destinationPlantDropdown != null) {
            // Hidden legacy dropdown. Keep it disabled from normal interaction.
            destinationPlantDropdown.setEnabled(false);
        }

        if (btnChangeDestination != null) {
            boolean canChangeLocation =
                    !isLoadingLocations && !reprocessLocations.isEmpty();

            btnChangeDestination.setEnabled(canChangeLocation);
            btnChangeDestination.setAlpha(canChangeLocation ? 1.0f : 0.55f);
        }

        if (selectedModel != null) {
            selectedModel.setEnabled(
                    eligible
                            && selectedDestinationLocationId != null
                            && selectedDestinationLocationId > 0
            );
            selectedModel.setAlpha(selectedModel.isEnabled() ? 1.0f : 0.55f);
        }

        if (etRemarks != null) {
            etRemarks.setEnabled(eligible);
        }

        if (updateStageBtn != null) {
            updateStageBtn.setVisibility(View.VISIBLE);

            if (!eligible) {
                updateStageBtn.setEnabled(false);
            }
        }

        int editorVisibility = eligible ? View.VISIBLE : View.GONE;

        if (ivEditQaCode != null) ivEditQaCode.setVisibility(editorVisibility);
        if (ivEditLastCode != null) ivEditLastCode.setVisibility(editorVisibility);
        if (ivEditProduct != null) ivEditProduct.setVisibility(editorVisibility);
        if (ivEditProductSKU != null) ivEditProductSKU.setVisibility(editorVisibility);
        if (ivEditProductSize != null) ivEditProductSize.setVisibility(editorVisibility);

        if (!eligible) {
            closeAllInlineEditors();

            if (lastCodeEditLayout != null) lastCodeEditLayout.setVisibility(View.GONE);
            if (lastCodeEditButtons != null) lastCodeEditButtons.setVisibility(View.GONE);

            if (defectsCard != null) defectsCard.setVisibility(View.GONE);
            if (llDefectsContainer != null) llDefectsContainer.removeAllViews();
        }

        updateTransferSummary();
        evaluateUpdateButtonState();
    }

    private void applyLockingByStage(String stage) {
        boolean locked = isStageLocked(stage);

        if (scannedStage != null) scannedStage.setEnabled(!locked);
        if (scannedQcStatus != null) scannedQcStatus.setEnabled(!locked);
        if (etRemarks != null) etRemarks.setEnabled(!locked);

        if (locked) {
            if (scannedStage != null) scannedStage.setHint("Locked after final stage");
            if (scannedQcStatus != null) scannedQcStatus.setHint("Locked");
        } else {
            if (scannedStage != null) scannedStage.setHint("");
            if (scannedQcStatus != null) scannedQcStatus.setHint("");
        }
    }

    private boolean isStageLocked(String stage) {
        if (stage == null) return false;
        String s = stage.trim().toLowerCase();
        return s.equals("ready for shipment") || s.equals("shipped");
    }

    private void handleStageSelectionForDefects() {
        if (selectedProduct == null || !isEligibleForReprocess(selectedProduct)) {
            if (defectsCard != null) defectsCard.setVisibility(View.GONE);
            if (llDefectsContainer != null) llDefectsContainer.removeAllViews();
            evaluateUpdateButtonState();
            return;
        }

        String selectedStageDisplay = scannedStage.getText() == null
                ? ""
                : scannedStage.getText().toString().trim();

        String stageKey = getKeyForValue(lastStagesMap, selectedStageDisplay);
        if (stageKey == null || stageKey.trim().isEmpty()) {
            stageKey = safeStage(selectedStageDisplay);
        }

        if (!"reprocess".equalsIgnoreCase(stageKey)) {
            if (defectsCard != null) defectsCard.setVisibility(View.GONE);
            if (llDefectsContainer != null) llDefectsContainer.removeAllViews();
            evaluateUpdateButtonState();
            return;
        }

        if (lastDefectsMap.containsKey("reprocess")) {
            populateDefectsForStage("reprocess");
            if (defectsCard != null) defectsCard.setVisibility(View.VISIBLE);
        } else {
            if (defectsCard != null) defectsCard.setVisibility(View.GONE);
            if (llDefectsContainer != null) llDefectsContainer.removeAllViews();
        }

        evaluateUpdateButtonState();
    }

    private void populateDefectsForStage(String stageKey) {
        if (llDefectsContainer == null) return;
        llDefectsContainer.removeAllViews();

        List<Map<String, String>> defects = lastDefectsMap.get(stageKey);
        if (defects == null) defects = new ArrayList<>();

        List<String> existingDefects = null;
        if (selectedProduct != null && selectedProduct.getLatestDefectsPoints() != null) {
            existingDefects = selectedProduct.getLatestDefectsPoints();
        }

        if (defects.isEmpty()) {
            MaterialTextView tv = new MaterialTextView(this);
            tv.setText("No defect points configured for this stage.");
            llDefectsContainer.addView(tv);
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

            cb.setOnCheckedChangeListener((buttonView, isChecked) -> {});

            llDefectsContainer.addView(cb);
        }
    }

    private void onUpdateClicked() {
        if (isSavingUpdate) {
            return;
        }

        if (selectedProduct == null || selectedReprocessProduct == null) {
            SnackbarHelper.showTopCenter(this, "No mattress loaded", false);
            return;
        }

        if (!isEligibleForReprocess(selectedProduct)) {
            applyReprocessEligibilityState();

            SnackbarHelper.showTopCenter(
                    this,
                    "Only a Packaging / PASS mattress can be moved to Reprocess.",
                    false
            );
            return;
        }

        if (selectedDestinationLocationId == null || selectedDestinationLocationId <= 0) {
            SnackbarHelper.showTopCenter(
                    this,
                    "Please select a destination plant.",
                    false
            );
            return;
        }

        // A fresh unused Bonding Plan model must be chosen from THIS destination.
        // Never reuse the mattress's old plan ID or a model loaded for another plant.
        if (pendingBondingProductId == null
                || pendingBondingProductId <= 0
                || pendingBondingProductLocationId == null
                || !sameLocation(
                pendingBondingProductLocationId,
                selectedDestinationLocationId
        )) {

            pendingBondingProductId = null;
            pendingBondingProductLocationId = null;

            SnackbarHelper.showTopCenter(
                    this,
                    "Select a model for "
                            + valueOrFallback(
                            selectedDestinationLocationName,
                            "the destination plant"
                    )
                            + ".",
                    false
            );

            showModelSelectDialog();
            return;
        }

        String stageDisplay =
                scannedStage.getText() == null
                        ? ""
                        : scannedStage.getText().toString().trim();

        String statusDisplay =
                scannedQcStatus.getText() == null
                        ? ""
                        : scannedQcStatus.getText().toString().trim();

        String stageKey = getKeyForValue(lastStagesMap, stageDisplay);
        if (stageKey == null || stageKey.trim().isEmpty()) {
            stageKey = safeStage(stageDisplay);
        }

        String statusKey = getKeyForValue(lastStatusMap, statusDisplay);
        if (statusKey == null || statusKey.trim().isEmpty()) {
            statusKey = safeStatus(statusDisplay);
        }

        if (!"reprocess".equalsIgnoreCase(stageKey)) {
            SnackbarHelper.showTopCenter(this, "Target stage must be Reprocess.", false);
            return;
        }

        if (!"RETURN".equalsIgnoreCase(statusKey)) {
            SnackbarHelper.showTopCenter(this, "Target status must be RETURN.", false);
            return;
        }

        String effectiveLastCode =
                pendingLastCode != null
                        ? pendingLastCode
                        : selectedProduct.getLastCode();

        String normalizedLastCode = LastCodeValidator.normalize(
                effectiveLastCode == null ? "" : effectiveLastCode
        );
        String lastCodeError = LastCodeValidator.getError(normalizedLastCode);

        if (lastCodeError != null) {
            SnackbarHelper.showTopCenter(this, lastCodeError, false);

            if (ivEditLastCode != null) {
                ivEditLastCode.performClick();
            }
            return;
        }

        String effectiveQa =
                pendingQa != null
                        ? pendingQa
                        : selectedProduct.getQAcode();

        if (effectiveQa == null || effectiveQa.trim().isEmpty()) {
            SnackbarHelper.showTopCenter(this, "QA Code is required.", false);
            return;
        }

        List<String> selectedDefects = new ArrayList<>();

        if (llDefectsContainer != null) {
            for (int i = 0; i < llDefectsContainer.getChildCount(); i++) {
                View v = llDefectsContainer.getChildAt(i);

                if (v instanceof CheckBox) {
                    CheckBox cb = (CheckBox) v;

                    if (cb.isChecked() && cb.getTag() != null) {
                        selectedDefects.add(cb.getTag().toString());
                    }
                }
            }
        }

        List<String> defectsToSend =
                selectedDefects.isEmpty()
                        ? null
                        : selectedDefects;

        String remarksInput =
                etRemarks == null || etRemarks.getText() == null
                        ? null
                        : etRemarks.getText().toString().trim();

        String remarksToSend =
                remarksInput == null || remarksInput.isEmpty()
                        ? null
                        : remarksInput;

        String effectiveProductName =
                pendingProductName != null
                        ? pendingProductName
                        : selectedProduct.getProductName();

        String effectiveSku =
                pendingSku != null
                        ? pendingSku
                        : selectedProduct.getSku();

        String effectiveSize =
                pendingSize != null
                        ? pendingSize
                        : selectedProduct.getSize();

        String effectiveModel =
                pendingModel != null
                        ? pendingModel
                        : selectedProduct.getModel();

        showReprocessConfirmationDialog(
                lastScannedTagId,
                effectiveProductName,
                effectiveSku,
                effectiveQa,
                normalizedLastCode,
                effectiveSize,
                effectiveModel,
                pendingBondingProductId,
                selectedDestinationLocationId,
                defectsToSend,
                remarksToSend
        );
    }

    private void showReprocessConfirmationDialog(
            @Nullable String tagId,
            @Nullable String productName,
            @Nullable String sku,
            @Nullable String qaCodeValue,
            @Nullable String lastCodeValue,
            @Nullable String size,
            @Nullable String model,
            @NonNull Long bondingPlanProductId,
            @NonNull Long destinationLocationId,
            @Nullable List<String> defectsPoints,
            @Nullable String remarks
    ) {
        if (isFinishing() || isDestroyed()) return;

        boolean crossPlant =
                sourceLocationId != null
                        && !sameLocation(sourceLocationId, destinationLocationId);

        String sourceName = valueOrFallback(sourceLocationName, "Current Plant");
        String destinationName =
                valueOrFallback(selectedDestinationLocationName, "Selected Plant");

        String title =
                crossPlant
                        ? "Confirm Plant Transfer"
                        : "Confirm Reprocess";

        String message;

        if (crossPlant) {
            message =
                    "Move mattress from "
                            + sourceName
                            + " to "
                            + destinationName
                            + " and start Reprocess?"
                            + "\n\n"
                            + "The mattress will change plant only after the server confirms this transaction.";
        } else {
            message =
                    "Start Reprocess at "
                            + destinationName
                            + "?"
                            + "\n\n"
                            + "The mattress will remain in the same plant.";
        }

        String positiveText =
                crossPlant
                        ? "Receive & Reprocess"
                        : "Start Reprocess";

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(
                        positiveText,
                        (dialog, which) -> performFinalReprocessSubmission(
                                tagId,
                                productName,
                                sku,
                                qaCodeValue,
                                lastCodeValue,
                                size,
                                model,
                                bondingPlanProductId,
                                destinationLocationId,
                                defectsPoints,
                                remarks
                        )
                )
                .show();
    }

    private void performFinalReprocessSubmission(
            @Nullable String tagId,
            @Nullable String productName,
            @Nullable String sku,
            @Nullable String qaCodeValue,
            @Nullable String lastCodeValue,
            @Nullable String size,
            @Nullable String model,
            @NonNull Long bondingPlanProductId,
            @NonNull Long destinationLocationId,
            @Nullable List<String> defectsPoints,
            @Nullable String remarks
    ) {
        if (isSavingUpdate) return;

        isSavingUpdate = true;

        if (updateStageBtn != null) {
            updateStageBtn.setEnabled(false);
        }

        saveProductFields(
                tagId,
                productName,
                sku,
                qaCodeValue,
                lastCodeValue,
                size,
                model,
                bondingPlanProductId,
                destinationLocationId,
                defectsPoints,
                remarks,
                () -> {
                    isSavingUpdate = false;
                    clearPendingProductEdits();

                    runOnUiThread(() -> {
                        if (updateStageBtn != null) {
                            updateStageBtn.setEnabled(false);
                        }

                        mainHandler.postDelayed(
                                ReprocessActivity.this::clearUI,
                                1200
                        );
                    });
                },
                error -> runOnUiThread(() -> {
                    isSavingUpdate = false;

                    evaluateUpdateButtonState();

                    SnackbarHelper.showTopCenter(
                            ReprocessActivity.this,
                            error,
                            false
                    );
                })
        );
    }

    private void showNoProductFound(String tagId) {
        hideEmptyScanState();

        lastScannedTagId = tagId;
        selectedProduct = null;
        selectedReprocessProduct = null;

        sourceLocationId = null;
        sourceLocationName = null;

        if (sourcePlantText != null) sourcePlantText.setText("-");
        if (defaultDestinationPlantText != null) {
            defaultDestinationPlantText.setText(
                    valueOrDash(
                            selectedDestinationLocationName != null
                                    ? selectedDestinationLocationName
                                    : defaultDestinationLocationName
                    )
            );
        }

        if (qaCode != null) qaCode.setText("-");
        if (lastCode != null) lastCode.setText("-");
        if (scannedProduct != null) scannedProduct.setText("No mattress found");
        if (scannedProductSKU != null) scannedProductSKU.setText("-");
        if (scannedActualFoamSize != null) scannedActualFoamSize.setText("Unknown");
        if (scannedSize != null) scannedSize.setText("Unknown");
        if (scannedStatus != null) scannedStatus.setText("N/A");

        if (scannedStage != null) scannedStage.setText("", false);
        if (scannedQcStatus != null) scannedQcStatus.setText("", false);

        if (selectedModel != null) {
            selectedModel.setText("Scan an eligible mattress first");
            selectedModel.setEnabled(false);
            selectedModel.setAlpha(0.55f);
        }

        if (scanResultCard != null) scanResultCard.setVisibility(View.VISIBLE);

        if (ivCardPrint != null) ivCardPrint.setVisibility(View.GONE);
        if (ivCardClear != null) ivCardClear.setVisibility(View.VISIBLE);

        closeAllInlineEditors();

        if (etRemarks != null) etRemarks.setText("");
        if (llDefectsContainer != null) llDefectsContainer.removeAllViews();
        if (defectsCard != null) defectsCard.setVisibility(View.GONE);

        clearPendingProductEdits();
        isSavingUpdate = false;

        updateTransferSummary();

        if (updateStageBtn != null) updateStageBtn.setEnabled(false);
    }

    private void clearUI() {
        if (selectedModel != null) {
            selectedModel.setText("Select Model First");
            selectedModel.setEnabled(false);
            selectedModel.setAlpha(0.55f);
        }

        if (scannedProduct != null) scannedProduct.setText("-");
        if (scannedProductSKU != null) scannedProductSKU.setText("-");
        if (qaCode != null) qaCode.setText("-");
        if (lastCode != null) lastCode.setText("-");

        if (scannedStage != null) scannedStage.setText("", false);
        if (scannedQcStatus != null) scannedQcStatus.setText("", false);

        if (scannedActualFoamSize != null) scannedActualFoamSize.setText("-");
        if (scannedSize != null) scannedSize.setText("-");
        if (scannedStatus != null) scannedStatus.setText("-");

        if (scanResultCard != null) scanResultCard.setVisibility(View.GONE);

        if (etRemarks != null) etRemarks.setText("");

        if (defectsCard != null) defectsCard.setVisibility(View.GONE);
        if (llDefectsContainer != null) llDefectsContainer.removeAllViews();

        if (ivCardClear != null) ivCardClear.setVisibility(View.GONE);
        if (ivCardPrint != null) ivCardPrint.setVisibility(View.GONE);

        closeAllInlineEditors();

        selectedProduct = null;
        selectedReprocessProduct = null;
        lastScannedTagId = null;

        sourceLocationId = null;
        sourceLocationName = null;
        preferredDestinationLocationId = null;

        if (sourcePlantText != null) sourcePlantText.setText("-");

        clearPendingProductEdits();
        isSavingUpdate = false;

        // Reset destination to a real selectable Active location for the next mattress.
        boolean destinationReset = false;

        if (isDestinationAvailable(defaultDestinationLocationId)) {
            destinationReset = selectDestinationById(defaultDestinationLocationId, false);
        }

        if (!destinationReset && !reprocessLocations.isEmpty()) {
            setDestinationSelection(reprocessLocations.get(0), false);
            destinationReset = true;
        }

        if (!destinationReset) {
            selectedDestinationLocationId = null;
            selectedDestinationLocationName = null;

            if (destinationPlantDropdown != null) {
                destinationPlantDropdown.setText("", false);
            }
        }

        if (defaultDestinationPlantText != null) {
            defaultDestinationPlantText.setText(
                    valueOrDash(
                            selectedDestinationLocationName != null
                                    ? selectedDestinationLocationName
                                    : defaultDestinationLocationName
                    )
            );
        }

        updateTransferSummary();
        evaluateUpdateButtonState();
        showEmptyScanState();

        Toast.makeText(this, "Cleared mattress details", Toast.LENGTH_SHORT).show();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        for (int hwKey : HARDWARE_KEYS) {
            if (keyCode == hwKey) {
                if (event != null && event.getRepeatCount() > 0) {
                    return true;
                }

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

        if (printerManager != null && !printerManager.isConnected()) {
            autoConnectSavedPrinterIfNeeded();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopRFIDScan();
        if (mDevice != null) mDevice.close();
    }

    @Override
    protected void onDestroy() {
        stopRFIDScan();
        mainHandler.removeCallbacksAndMessages(null);

        if (printerManager != null && printerManager.isConnected()) {
            printerManager.disconnect();
        }

        bgExecutor.shutdownNow();
        binding = null;
        super.onDestroy();
    }

    private void fetchStagesAndStatuses(String latestStage, String latestStatus, String latestRemarks) {
        if (isFinishing() || isDestroyed()) return;

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);
        StagesStatusRequest request = new StagesStatusRequest(latestStage, latestStatus, latestRemarks);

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
                        ReprocessActivity.this,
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

                Log.e("API_ERROR", "Stages/status API failed", t);

                Toast.makeText(
                        ReprocessActivity.this,
                        "Unable to load stages/status. Please check your internet connection.",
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

        lastStagesMap = null;
        lastStatusMap = null;
        lastDefectsMap.clear();

        List<String> allowedStageKeys = new ArrayList<>();

        if (response != null && response.isSuccess() && response.getData() != null) {
            StagesStatusResponse.Data data = response.getData();

            if (data.getStages() != null) {
                lastStagesMap = data.getStages();
            }

            if (data.getStatus() != null) {
                lastStatusMap = data.getStatus();
            }

            if (data.getDefectPoints() != null) {
                lastDefectsMap.putAll(data.getDefectPoints());
            }

            if (data.getAllowedStages() != null) {
                allowedStageKeys = data.getAllowedStages();
            }
        }

        lastAllowedStageKeys = new ArrayList<>(allowedStageKeys);
        PrefHelper.saveAllowedStages(ReprocessActivity.this, allowedStageKeys);

        String displayReprocess = getValueForKey(lastStagesMap, "reprocess");
        if (displayReprocess == null || displayReprocess.trim().isEmpty()) {
            displayReprocess = "Reprocess";
        }

        String displayReturn = getValueForKey(lastStatusMap, "RETURN");
        if (displayReturn == null || displayReturn.trim().isEmpty()) {
            displayReturn = "RETURN";
        }

        ArrayAdapter<String> stageAdapter = new ArrayAdapter<>(
                ReprocessActivity.this,
                android.R.layout.simple_dropdown_item_1line,
                new String[]{displayReprocess}
        );
        scannedStage.setAdapter(stageAdapter);
        scannedStage.setThreshold(0);

        ArrayAdapter<String> qcAdapter = new ArrayAdapter<>(
                ReprocessActivity.this,
                android.R.layout.simple_dropdown_item_1line,
                new String[]{displayReturn}
        );
        scannedQcStatus.setAdapter(qcAdapter);
        scannedQcStatus.setThreshold(0);

        if (selectedProduct != null && isEligibleForReprocess(selectedProduct)) {
            // There is only one legal target in this dedicated screen,
            // so preselect it automatically.
            scannedStage.setText(displayReprocess, false);
            scannedQcStatus.setText(displayReturn, false);
        } else {
            String currentStageDisplay = getValueForKey(lastStagesMap, latestStage);
            if (currentStageDisplay == null || currentStageDisplay.trim().isEmpty()) {
                currentStageDisplay = displayStageFallback(latestStage);
            }

            String currentStatusDisplay = getValueForKey(lastStatusMap, latestStatus);
            if (currentStatusDisplay == null || currentStatusDisplay.trim().isEmpty()) {
                currentStatusDisplay = latestStatus == null ? "" : latestStatus.trim();
            }

            scannedStage.setText(currentStageDisplay, false);
            scannedQcStatus.setText(currentStatusDisplay, false);
        }

        applyReprocessEligibilityState();
        handleStageSelectionForDefects();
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
        boolean hideEditors = !isEligibleForReprocess(selectedProduct);

        if (stageKeyOrDisplay != null) {
            String s = stageKeyOrDisplay.trim().toLowerCase();

            if ("ready for shipment".equalsIgnoreCase(s) || "shipped".equalsIgnoreCase(s)) {
                hideEditors = true;
            } else {
                String possibleKey = getKeyForValue(lastStagesMap, s);

                if (possibleKey != null &&
                        (possibleKey.equalsIgnoreCase("ready for shipment") ||
                                possibleKey.equalsIgnoreCase("shipped"))) {
                    hideEditors = true;
                }
            }
        }

        final int vis = hideEditors ? View.GONE : View.VISIBLE;

        if (ivEditQaCode != null) ivEditQaCode.setVisibility(vis);
        if (ivEditProduct != null) ivEditProduct.setVisibility(vis);
        if (ivEditProductSKU != null) ivEditProductSKU.setVisibility(vis);
        if (ivEditProductSize != null) ivEditProductSize.setVisibility(vis);

        if (hideEditors) {
            if (productEditLayout != null) productEditLayout.setVisibility(View.GONE);
            if (productEditButtons != null) productEditButtons.setVisibility(View.GONE);
            if (productSkuEditLayout != null) productSkuEditLayout.setVisibility(View.GONE);
            if (productSkuEditButtons != null) productSkuEditButtons.setVisibility(View.GONE);
            if (productSizeEditLayout != null) productSizeEditLayout.setVisibility(View.GONE);
            if (productSizeEditButtons != null) productSizeEditButtons.setVisibility(View.GONE);
            if (etProductNameEdit != null) etProductNameEdit.setText("");
            if (etProductSkuEdit != null) etProductSkuEdit.setText("");
            if (etProductSizeEdit != null) etProductSizeEdit.setText("");

            if (qaEditLayout != null) qaEditLayout.setVisibility(View.GONE);
            if (qaEditButtons != null) qaEditButtons.setVisibility(View.GONE);
            if (etQaEdit != null) etQaEdit.setText("");

            hideKeyboard(etProductNameEdit);
            hideKeyboard(etProductSkuEdit);
            hideKeyboard(etProductSizeEdit);
            hideKeyboard(etQaEdit);
        }
    }

    private void evaluateUpdateButtonState() {
        if (updateStageBtn == null) return;

        if (isSavingUpdate) {
            updateStageBtn.setEnabled(false);
            updateStageBtn.setText("Saving Reprocess...");
            return;
        }

        if (selectedProduct == null
                || selectedReprocessProduct == null
                || !isEligibleForReprocess(selectedProduct)) {

            updateStageBtn.setEnabled(false);
            updateStageBtn.setText("Review & Start Reprocess");
            return;
        }

        if (selectedDestinationLocationId == null
                || selectedDestinationLocationId <= 0
                || !isDestinationAvailable(selectedDestinationLocationId)) {

            updateStageBtn.setEnabled(false);
            updateStageBtn.setText("Select Destination Plant");
            return;
        }

        // From here onward keep the button actionable. onUpdateClicked()
        // guides the operator to the next missing step instead of leaving
        // a disabled button with no explanation.
        updateStageBtn.setEnabled(true);

        boolean modelReady =
                pendingBondingProductId != null
                        && pendingBondingProductId > 0
                        && pendingBondingProductLocationId != null
                        && sameLocation(
                        pendingBondingProductLocationId,
                        selectedDestinationLocationId
                );

        if (!modelReady) {
            updateStageBtn.setText("Select Model / QA");
            return;
        }

        String effectiveLastCode =
                pendingLastCode != null
                        ? pendingLastCode
                        : selectedProduct.getLastCode();

        String normalizedLastCode = LastCodeValidator.normalize(
                effectiveLastCode == null ? "" : effectiveLastCode
        );

        boolean lastCodeReady =
                LastCodeValidator.getError(normalizedLastCode) == null;

        if (!lastCodeReady) {
            updateStageBtn.setText("Enter Last Code");
            return;
        }

        boolean crossPlant =
                sourceLocationId != null
                        && !sameLocation(
                        sourceLocationId,
                        selectedDestinationLocationId
                );

        updateStageBtn.setText(
                crossPlant
                        ? "Review Transfer & Reprocess"
                        : "Review & Start Reprocess"
        );
    }

    private void showConfirmPrintDialog(BondingProductModel product) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Confirm Print")
                .setMessage("Do you want to take print?")
                .setPositiveButton("Yes", (dialog, which) -> {
                    try {
                        String qaCode = product != null ? product.getQAcode() : "TEST";
                        String productName = product != null ? product.getProductName() : "TEST PRINT";
                        String size = product != null ? product.getSize() : "-";
                        String stage = product != null ? product.getLatestStage() : "-";
                        String status = product != null ? product.getLatestStatus() : "-";
                        String sku = product != null ? product.getSku() : "-";
                        String referenceCode = product != null ? product.getReferenceCode() : "-";

                        printerManager.printProductLabel(
                                qaCode,
                                productName,
                                size,
                                stage,
                                status,
                                sku,
                                referenceCode
                        );

                        Log.d("PRINT_SUCCESS", "Label printed successfully");

                    } catch (Exception e) {
                        Log.e("PRINT_ERROR", "Failed to print: " + e.getMessage(), e);
                        Toast.makeText(this, "Print failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("No", null)
                .show();
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    private void hideProductEditor() {
        if (productEditLayout != null) productEditLayout.setVisibility(View.GONE);
        if (productEditButtons != null) productEditButtons.setVisibility(View.GONE);
        if (etProductNameEdit != null) etProductNameEdit.setText("");

        hideKeyboard(etProductNameEdit);

        if (btnSaveProduct != null) btnSaveProduct.setEnabled(true);
    }

    private void showKeyboard(View v) {
        if (v == null) return;

        v.post(() -> {
            v.requestFocus();

            InputMethodManager imm =
                    (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);

            if (imm != null) imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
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
                                   @Nullable String qa_code,
                                   @Nullable String lastCode,
                                   @Nullable String size,
                                   @Nullable String model,
                                   @Nullable Long bondingPlanProductId,
                                   @Nullable Long destinationLocationId,
                                   @Nullable List<String> defectsPoints,
                                   @Nullable String remarks,
                                   @NonNull Runnable onSuccess,
                                   @NonNull java.util.function.Consumer<String> onError) {

        if (!isEligibleForReprocess(selectedProduct)) {
            onError.accept("Only a Packaging / PASS mattress can be moved to Reprocess.");
            return;
        }

        if (destinationLocationId == null || destinationLocationId <= 0) {
            onError.accept("Destination plant is required.");
            return;
        }

        if (bondingPlanProductId == null || bondingPlanProductId <= 0) {
            onError.accept("Please select a valid model for the destination plant.");
            return;
        }

        if (scanStatusText != null) {
            scanStatusText.setText(
                    sameLocation(sourceLocationId, destinationLocationId)
                            ? "Starting Reprocess..."
                            : "Receiving & starting Reprocess..."
            );
            scanStatusText.setVisibility(View.VISIBLE);
        }

        List<String> defectsToSend =
                (defectsPoints == null || defectsPoints.isEmpty())
                        ? null
                        : defectsPoints;

        String remarksToSend =
                (remarks == null || remarks.trim().isEmpty())
                        ? null
                        : remarks.trim();

        UpdateReprocessProductRequest req =
                new UpdateReprocessProductRequest(
                        tagId,
                        productName,
                        sku,
                        qa_code,
                        lastCode,
                        size,
                        model,
                        bondingPlanProductId,
                        destinationLocationId,
                        defectsToSend,
                        remarksToSend
                );

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);

        apiService.updateReprocessProductStage(req)
                .enqueue(new Callback<ReprocessTagResponse>() {
                    @Override
                    public void onResponse(
                            Call<ReprocessTagResponse> call,
                            Response<ReprocessTagResponse> response
                    ) {

                        if (canUpdateUi() && scanStatusText != null) {
                            scanStatusText.setVisibility(View.GONE);
                        }

                        try {
                            if (response.isSuccessful() && response.body() != null) {
                                ReprocessTagResponse body = response.body();

                                if (body.isSuccess()) {
                                    if (body.getProduct() != null) {
                                        // The screen clears shortly after success.
                                        // Keep the returned shared product only for any
                                        // success-time printing/UI callback compatibility.
                                        selectedProduct = body.getProduct();
                                    }

                                    if (canUpdateUi()) {
                                        runOnUiThread(() -> {
                                            String successMsg;

                                            if (body.getMessage() != null
                                                    && !body.getMessage().trim().isEmpty()) {

                                                successMsg = body.getMessage().trim();

                                            } else if (body.isLocationTransferred()) {

                                                successMsg =
                                                        "Mattress received at "
                                                                + locationNameFromResponse(
                                                                body.getDestinationLocation(),
                                                                selectedDestinationLocationName
                                                        )
                                                                + " and moved to Reprocess.";

                                            } else {

                                                successMsg =
                                                        "Mattress moved to Reprocess successfully.";
                                            }

                                            SnackbarHelper.showTopCenter(
                                                    ReprocessActivity.this,
                                                    successMsg,
                                                    true
                                            );

                                            onSuccess.run();
                                        });
                                    } else {
                                        isSavingUpdate = false;
                                    }
                                    return;
                                }

                                String serverMessage =
                                        body.getMessage() != null
                                                && !body.getMessage().trim().isEmpty()
                                                ? body.getMessage().trim()
                                                : "Failed to start Reprocess";

                                if (canUpdateUi()) {
                                    runOnUiThread(() -> onError.accept(serverMessage));
                                } else {
                                    isSavingUpdate = false;
                                }
                                return;
                            }

                            String tempErrorMsg = "Failed to start Reprocess";

                            if (response.errorBody() != null) {
                                try {
                                    String errorJson = response.errorBody().string();
                                    JSONObject obj = new JSONObject(errorJson);

                                    if (obj.has("message")) {
                                        tempErrorMsg = obj.getString("message");
                                    }
                                } catch (Exception ignored) {
                                }
                            }

                            final String finalErrorMsg = tempErrorMsg;

                            if (canUpdateUi()) {
                                runOnUiThread(() -> onError.accept(finalErrorMsg));
                            } else {
                                isSavingUpdate = false;
                            }

                        } catch (Exception e) {
                            Log.e("API_ERROR", "Unhandled Reprocess response exception", e);

                            if (canUpdateUi()) {
                                runOnUiThread(() ->
                                        onError.accept("Unexpected server response")
                                );
                            } else {
                                isSavingUpdate = false;
                            }
                        }
                    }

                    @Override
                    public void onFailure(Call<ReprocessTagResponse> call, Throwable t) {
                        Log.e("API_ERROR", "saveProductFields failed", t);

                        if (canUpdateUi() && scanStatusText != null) {
                            scanStatusText.setVisibility(View.GONE);
                        }

                        if (canUpdateUi()) {
                            runOnUiThread(() ->
                                    onError.accept(
                                            "Unable to connect to server. Please check your internet connection."
                                    )
                            );
                        } else {
                            isSavingUpdate = false;
                        }
                    }
                });
    }


    private boolean canUpdateUi() {
        return !isFinishing() && !isDestroyed();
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

    private void commitProductEditLocally() {
        if (etProductNameEdit == null || productEditLayout == null) return;

        String newName = etProductNameEdit.getText() == null ? "" : etProductNameEdit.getText().toString().trim();

        if (newName.isEmpty()) {
            productEditLayout.setError("Product name cannot be empty");
            etProductNameEdit.requestFocus();
            return;
        }

        productEditLayout.setError(null);
        pendingProductName = newName;
        hasPendingEdits = true;

        if (scannedProduct != null) scannedProduct.setText(newName);

        if (selectedProduct != null) {
            try {
                selectedProduct.setProductName(newName);
            } catch (Exception ignored) {}
        }

        hideProductEditor();
        SnackbarHelper.showTopCenter(this, "Product edited (will save on Reprocess)", true);
    }

    private void commitSkuEditLocally() {
        if (etProductSkuEdit == null || productSkuEditLayout == null) return;

        String newSku = etProductSkuEdit.getText() == null ? "" : etProductSkuEdit.getText().toString().trim();

        if (newSku.isEmpty()) {
            productSkuEditLayout.setError("SKU cannot be empty");
            etProductSkuEdit.requestFocus();
            return;
        }

        productSkuEditLayout.setError(null);
        pendingSku = newSku;
        hasPendingEdits = true;

        if (scannedProductSKU != null) scannedProductSKU.setText(newSku);

        if (selectedProduct != null) {
            try {
                selectedProduct.setSku(newSku);
            } catch (Exception ignored) {}
        }

        if (productSkuEditLayout != null) productSkuEditLayout.setVisibility(View.GONE);
        if (productSkuEditButtons != null) productSkuEditButtons.setVisibility(View.GONE);

        hideKeyboard(etProductSkuEdit);
        SnackbarHelper.showTopCenter(this, "SKU edited (will save on Reprocess)", true);
    }

    private void commitQaEditLocally() {
        if (etQaEdit == null || qaEditLayout == null) return;

        String newQa = etQaEdit.getText() == null ? "" : etQaEdit.getText().toString().trim();

        if (newQa.isEmpty()) {
            qaEditLayout.setError("QA code cannot be empty");
            etQaEdit.requestFocus();
            return;
        }

        qaEditLayout.setError(null);
        pendingQa = newQa;
        hasPendingEdits = true;

        if (qaCode != null) qaCode.setText(newQa);

        if (selectedProduct != null) {
            try {
                selectedProduct.setQAcode(newQa);
            } catch (Exception ignored) {}
        }

        if (qaEditLayout != null) qaEditLayout.setVisibility(View.GONE);
        if (qaEditButtons != null) qaEditButtons.setVisibility(View.GONE);

        hideKeyboard(etQaEdit);
        SnackbarHelper.showTopCenter(this, "QA edited (will save on Reprocess)", true);
    }

    private void commitLastCodeEditLocally() {
        if (etLastCodeEdit == null || lastCodeEditLayout == null) return;

        String raw = etLastCodeEdit.getText() == null
                ? ""
                : etLastCodeEdit.getText().toString().trim();

        String normalized = LastCodeValidator.normalize(raw);
        String error = LastCodeValidator.getError(normalized);

        if (error != null) {
            lastCodeEditLayout.setError(error);
            etLastCodeEdit.requestFocus();
            return;
        }

        lastCodeEditLayout.setError(null);
        hasPendingEdits = true;
        pendingLastCode = normalized;

        if (lastCode != null) {
            lastCode.setText(normalized);
        }

        if (selectedProduct != null) {
            try {
                selectedProduct.setLastCode(normalized);
            } catch (Exception ignored) {}
        }

        lastCodeEditLayout.setVisibility(View.GONE);
        lastCodeEditButtons.setVisibility(View.GONE);
        hideKeyboard(etLastCodeEdit);

        SnackbarHelper.showTopCenter(
                this,
                "Last code edited (will save on Reprocess)",
                true
        );

        evaluateUpdateButtonState();
    }

    private void commitSizeEditLocally() {
        if (etProductSizeEdit == null || productSizeEditLayout == null) return;

        String newSize = etProductSizeEdit.getText() == null ? "" : etProductSizeEdit.getText().toString().trim();

        if (newSize.isEmpty()) {
            productSizeEditLayout.setError("Size cannot be empty");
            etProductSizeEdit.requestFocus();
            return;
        }

        productSizeEditLayout.setError(null);
        pendingSize = newSize;
        hasPendingEdits = true;

        if (scannedSize != null) scannedSize.setText(newSize);

        if (selectedProduct != null) {
            try {
                selectedProduct.setSize(newSize);
            } catch (Exception ignored) {}
        }

        if (productSizeEditLayout != null) productSizeEditLayout.setVisibility(View.GONE);
        if (productSizeEditButtons != null) productSizeEditButtons.setVisibility(View.GONE);

        hideKeyboard(etProductSizeEdit);
        SnackbarHelper.showTopCenter(this, "Size edited (will save on Reprocess)", true);
    }

    private boolean ensureModelSelectedBeforeEdit() {
        if (selectedProduct == null) return false;

        String model = null;

        try {
            model = selectedProduct.getModel();
        } catch (Exception ignored) {}

        if (model == null || model.trim().isEmpty()) {
            showModelSelectDialog();
            return true;
        }

        return false;
    }

    private void showModelSelectDialog() {
        if (isModelSelectionInProgress) return;

        if (selectedProduct == null || !isEligibleForReprocess(selectedProduct)) {
            SnackbarHelper.showTopCenter(
                    this,
                    "Scan an eligible Packaging / PASS mattress first.",
                    false
            );
            return;
        }

        if (selectedDestinationLocationId == null
                || selectedDestinationLocationId <= 0
                || !isDestinationAvailable(selectedDestinationLocationId)) {

            selectedDestinationLocationId = null;
            selectedDestinationLocationName = null;
            pendingBondingProductId = null;
            pendingBondingProductLocationId = null;

            SnackbarHelper.showTopCenter(
                    this,
                    "Select an active destination plant before choosing a model.",
                    false
            );

            loadReprocessLocations(null);
            evaluateUpdateButtonState();
            return;
        }

        final Long requestDestinationLocationId = selectedDestinationLocationId;
        final String requestDestinationName =
                valueOrFallback(
                        selectedDestinationLocationName,
                        "selected destination"
                );

        isModelSelectionInProgress = true;

        final androidx.appcompat.app.AlertDialog loading =
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Select Model / QA")
                        .setMessage("Loading models for " + requestDestinationName + "...")
                        .setCancelable(false)
                        .show();

        BondingProductsRequest req = new BondingProductsRequest();
        req.setSearch("");
        req.setPage(1);
        req.setLimit(200);

        ApiService apiService = ApiClient.getClient(this).create(ApiService.class);

        apiService.getReprocessPlanProducts(
                requestDestinationLocationId,
                req
        ).enqueue(new Callback<BondingResponse>() {
            @Override
            public void onResponse(
                    Call<BondingResponse> call,
                    Response<BondingResponse> response
            ) {
                isModelSelectionInProgress = false;

                try {
                    loading.dismiss();
                } catch (Exception ignored) {
                }

                if (isFinishing() || isDestroyed()) return;

                // User/session state must still point at the same destination
                // for which this model request was made.
                if (!sameLocation(
                        requestDestinationLocationId,
                        selectedDestinationLocationId
                )) {
                    SnackbarHelper.showTopCenter(
                            ReprocessActivity.this,
                            "Destination changed. Please load models again.",
                            false
                    );
                    evaluateUpdateButtonState();
                    return;
                }

                if (response.isSuccessful()
                        && response.body() != null
                        && response.body().isSuccess()) {

                    List<BondingProduct> products = response.body().getProducts();

                    if (products == null) {
                        products = new ArrayList<>();
                    }

                    showModelSelectionDialogFromList(
                            products,
                            requestDestinationLocationId,
                            requestDestinationName
                    );
                    return;
                }

                String message = extractApiErrorMessage(
                        response,
                        "No unused models are available for "
                                + requestDestinationName
                                + ".",
                        "REPROCESS_PLAN_PRODUCTS"
                );

                if (response.code() == 422
                        && message.toLowerCase().contains("not active")) {

                    selectedDestinationLocationId = null;
                    selectedDestinationLocationName = null;
                    pendingBondingProductId = null;
                    pendingBondingProductLocationId = null;

                    if (destinationPlantDropdown != null) {
                        destinationPlantDropdown.setText("", false);
                    }

                    if (defaultDestinationPlantText != null) {
                        defaultDestinationPlantText.setText("-");
                    }

                    loadReprocessLocations(null);
                }

                showNoModelsDialog(message);
                evaluateUpdateButtonState();
            }

            @Override
            public void onFailure(Call<BondingResponse> call, Throwable t) {
                isModelSelectionInProgress = false;

                try {
                    loading.dismiss();
                } catch (Exception ignored) {
                }

                if (isFinishing() || isDestroyed()) return;

                Log.e("REPROCESS_PLAN_PRODUCTS", "Model API failed", t);

                showNoModelsDialog(
                        "Unable to load models for "
                                + requestDestinationName
                                + ". Please check your internet connection and try again."
                );

                evaluateUpdateButtonState();
            }
        });
    }


    private String extractApiErrorMessage(
            @NonNull Response<?> response,
            @NonNull String fallback,
            @NonNull String logTag
    ) {
        String rawBody = null;
        String message = fallback;

        try {
            if (response.errorBody() != null) {
                rawBody = response.errorBody().string();
            }

            if (rawBody != null && !rawBody.trim().isEmpty()) {
                JSONObject obj = new JSONObject(rawBody);

                if (obj.has("message")) {
                    String serverMessage = obj.optString("message", "").trim();
                    if (!serverMessage.isEmpty()) {
                        message = serverMessage;
                    }
                }

                // Laravel validation payload: { errors: { field: [message] } }
                if (obj.has("errors")) {
                    JSONObject errors = obj.optJSONObject("errors");
                    if (errors != null) {
                        java.util.Iterator<String> keys = errors.keys();
                        if (keys.hasNext()) {
                            String key = keys.next();
                            Object value = errors.opt(key);

                            if (value instanceof org.json.JSONArray
                                    && ((org.json.JSONArray) value).length() > 0) {
                                String validationMessage =
                                        ((org.json.JSONArray) value).optString(0, "").trim();

                                if (!validationMessage.isEmpty()) {
                                    message = validationMessage;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(logTag, "Unable to parse API error body", e);
        }

        Log.e(
                logTag,
                "HTTP " + response.code()
                        + (rawBody == null ? "" : " body=" + rawBody)
        );

        return message;
    }

    private void showNoModelsDialog(String message) {
        if (isFinishing() || isDestroyed()) return;

        new androidx.appcompat.app.AlertDialog.Builder(ReprocessActivity.this)
                .setTitle("No models")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private void showModelSelectionDialogFromList(
            List<BondingProduct> products,
            @NonNull Long modelDestinationLocationId,
            @NonNull String modelDestinationName
    ) {
        if (isFinishing() || isDestroyed()) return;

        if (products == null || products.isEmpty()) {
            showNoModelsDialog(
                    "No unused models are available for "
                            + modelDestinationName
                            + "."
            );
            return;
        }

        View dialogView = getLayoutInflater().inflate(R.layout.dialog_product_select, null);

        androidx.appcompat.app.AlertDialog dialog =
                new androidx.appcompat.app.AlertDialog.Builder(ReprocessActivity.this)
                        .setView(dialogView)
                        .create();

        TextInputEditText etSearch = dialogView.findViewById(R.id.etDialogSearch);
        RecyclerView rv = dialogView.findViewById(R.id.rvDialogResults);
        TextView tvNo = dialogView.findViewById(R.id.tvDialogNoResults);

        rv.setLayoutManager(new LinearLayoutManager(ReprocessActivity.this));

        ProductSelectAdapter adapter =
                new ProductSelectAdapter(products, product -> {
                    if (!sameLocation(
                            modelDestinationLocationId,
                            selectedDestinationLocationId
                    )) {
                        dialog.dismiss();

                        SnackbarHelper.showTopCenter(
                                ReprocessActivity.this,
                                "Destination changed. Select a model for the current destination.",
                                false
                        );

                        resetDestinationDependentSelection();
                        evaluateUpdateButtonState();
                        return;
                    }

                    dialog.dismiss();

                    String chosenQa = product.getQaCode();

                    try {
                        pendingBondingProductId = Long.valueOf(product.getId());
                    } catch (Exception ignored) {
                        pendingBondingProductId = null;
                    }

                    if (pendingBondingProductId == null || pendingBondingProductId <= 0) {
                        pendingBondingProductLocationId = null;

                        SnackbarHelper.showTopCenter(
                                ReprocessActivity.this,
                                "Invalid model selected. Please choose another model.",
                                false
                        );
                        evaluateUpdateButtonState();
                        return;
                    }

                    pendingBondingProductLocationId = modelDestinationLocationId;

                    if (selectedModel != null) {
                        String chosenModel = product.getModel();
                        selectedModel.setText(
                                chosenModel == null || chosenModel.trim().isEmpty()
                                        ? "QA: " + chosenQa
                                        : "Model: " + chosenModel.trim()
                        );
                    }

                    // Every Reprocess cycle needs a fresh Last Code.
                    pendingLastCode = null;

                    if (destinationPlantLayout != null) {
                        destinationPlantLayout.setError(null);
                    }

                    if (lastCode != null) {
                        lastCode.setText("-");
                    }

                    if (etLastCodeEdit != null) {
                        etLastCodeEdit.setText("");
                    }

                    if (selectedProduct != null) {
                        try {
                            selectedProduct.setLastCode(null);
                        } catch (Exception ignored) {}
                    }

                    pendingQa = chosenQa;
                    pendingProductName = product.getProductName();
                    pendingSku = product.getSku();
                    pendingSize = product.getSize();
                    pendingModel = product.getModel();
                    hasPendingEdits = true;

                    if (selectedProduct != null) {
                        try {
                            selectedProduct.setQAcode(chosenQa);
                            selectedProduct.setProductName(pendingProductName);
                            selectedProduct.setSku(pendingSku);
                            selectedProduct.setSize(pendingSize);
                            selectedProduct.setModel(pendingModel);
                            selectedProduct.setBondingPlanProductId(pendingBondingProductId);
                        } catch (Exception ignored) {}
                    }

                    if (qaCode != null) qaCode.setText(chosenQa);

                    if (scannedProduct != null && pendingProductName != null) {
                        scannedProduct.setText(pendingProductName);
                    }

                    if (scannedProductSKU != null && pendingSku != null) {
                        scannedProductSKU.setText(pendingSku);
                    }

                    if (scannedSize != null && pendingSize != null) {
                        scannedSize.setText(pendingSize);
                    }

                    SnackbarHelper.showTopCenter(
                            ReprocessActivity.this,
                            "Model selected for "
                                    + modelDestinationName
                                    + ". Enter the new Last Code.",
                            true
                    );

                    evaluateUpdateButtonState();

                    if (ivEditLastCode != null) {
                        mainHandler.postDelayed(
                                () -> {
                                    if (!isFinishing() && !isDestroyed()) {
                                        ivEditLastCode.performClick();
                                    }
                                },
                                150
                        );
                    }
                });

        rv.setAdapter(adapter);

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                String q = s == null ? "" : s.toString().trim();
                adapter.filter(q);
                tvNo.setVisibility(adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
            }
        });

        etSearch.setHint("Search QA, model, name or serial");
        tvNo.setVisibility(adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);

        dialog.show();
    }
}