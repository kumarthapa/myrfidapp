package com.sleepcompany.rfidapp.util;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;

import com.sleepcompany.rfidapp.zpSDK.BluetoothSocket;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Flexible PrinterManager supporting ZPL (via existing zpSDK or RFCOMM fallback),
 * TSPL (native RFCOMM) and ESC_POS (native RFCOMM).
 *
 * - Chooses command language per-MAC from API cache or hardcoded fallback
 * - Uses zpSDK when available for ZPL (keeps compatibility), otherwise uses native socket
 * - Ensures callbacks are posted on main thread
 * - Uses cached backend printers when available
 * - Uses ALLOWED_MACS only when no valid backend printer cache exists
 */
public class PrinterManager {

    private static final int REQUEST_BLUETOOTH_PERMISSIONS = 4201;

    public enum ConnectionType { NONE, BLUETOOTH }
    // optional language keys (strings used in PrefHelper)
    private static final String LANG_AUTO = "AUTO";
    private static final String LANG_ZPL = "ZPL";
    private static final String LANG_TSPL = "TSPL";
    private static final String LANG_ESC = "ESC_POS";

    // Final fallback only. These MACs are used when the login API has not
    // supplied printers and no previously cached API printer list exists.
    private static final String[] ALLOWED_MACS = new String[]{
            "DC:0D:30:1F:65:20",   // DCode DC-3M (example) TSPL
            "DC:0D:30:1F:65:BD",   // DCode DC-3M (example) TSPL
            "DC:0D:30:1F:63:10",   // DCode DC-3M (example) TSPL
            "DC:0D:30:1F:63:E7",   // DCode DC-3M (example) TSPL
            "DC:0D:30:1F:62:F1",   // DCode DC-3M (example) TSPL
            "00:32:04:81:17:45",  // CC3 ZPL
            "00:40:43:37:68:21",  // CC3 ZPL
            "C0:40:43:37:68:21",  // CC3 ZPL
            "00:42:18:85:58:42",  // CC3 ZPL
            "00:28:37:88:08:83",  // CC3 ZPL --- new
            "00:19:00:74:06:10",  // CC3 ZPL
            "00:36:77:52:87:28",  // CC3 ZPL
            "00:15:72:40:15:70",  // CC3 ZPL
            "44:B7:D0:2B:FC:D6",  // Desktop printer --- New
    };

    private final Map<String, String> hardcodedPrinterLanguages = new HashMap<>();

    public interface PrinterCallback {
        void onPrinterConnected(@NonNull String deviceInfo);
        void onPrinterDisconnected();
        void onPrintSuccess();
        void onPrintError(@NonNull String error);
    }

    private final Context context;
    private final Activity activity;
    private final PrinterCallback callback;

    private ConnectionType currentConnection = ConnectionType.NONE;
    private boolean isConnected = false;
    private String deviceInfo = "";

    // whether current connection uses vendor SDK (zpSDK) or native RFCOMM socket
    private boolean usingSdk = false;

    // native RFCOMM socket (android.bluetooth.BluetoothSocket) kept closed when not used
    private android.bluetooth.BluetoothSocket nativeSocket = null;

    private final BluetoothAdapter btAdapter;
    private static final String DEFAULT_CHARSET_ZPL = "UTF-8";
    private static final String DEFAULT_CHARSET_TSPL = "GBK";
    private static final String DEFAULT_CHARSET_ESC = "UTF-8";

    // ============================================================
    // PRODUCT LABEL CONFIGURATION
    // ============================================================
    // Keep all label sizing / position values here so future
    // adjustments do not require editing the ZPL / TSPL generators.
    //
    // Current requirement:
    // - QA code, Name and Size are larger.
    // - SKU and Ref Code stay at the existing size.
    // - QR code settings stay exactly the same.
    private static final class ProductLabelConfig {

        private ProductLabelConfig() {
            // Utility configuration class.
        }

        // ---------------- LABEL ----------------
        static final int LABEL_WIDTH_MM = 60;
        static final int LABEL_HEIGHT_MM = 40;
        static final int LABEL_GAP_MM = 2;

        // ---------------- COMMON POSITIONS ----------------
        // QA begins exactly at the QR code's X position.
        // Keep the QR code itself and all other content in their original places.
        static final int QR_X = 50;
        static final int QA_X = QR_X;
        static final int QA_Y = 30;

        // Never split the QA code: keep all its characters on one line.
        static final int QA_MAX_CHARS_PER_LINE = Integer.MAX_VALUE;
        static final int QA_SECOND_LINE_Y = 72;

        // When QA uses two lines, move the complete content block
        // (QR, Name, Size, SKU, Ref Code) slightly lower.
        static final int QA_WRAPPED_CONTENT_SHIFT_Y = 10;

        static final int QR_Y = 120;

        static final int TEXT_X = 160;

        static final int NAME_Y = 120;
        static final int NAME_SECOND_LINE_X = TEXT_X;
        static final int NAME_SECOND_LINE_Y = 160;

        // Positions when the name fits on one line.
        // Extra breathing room is kept after Size.
        static final int SIZE_Y = 170;
        static final int SKU_Y = 235;
        static final int REF_Y = 280;

        // Positions when the name uses the second line.
        static final int WRAPPED_SIZE_Y = 205;
        static final int WRAPPED_SKU_Y = 265;
        static final int WRAPPED_REF_Y = 310;

        // ---------------- NAME WRAPPING ----------------
        // Product-name characters only; "Name: " is added separately.
        // Change this one value later if the physical print needs an
        // earlier or later line break.
        static final int NAME_MAX_CHARS_PER_LINE = 14;

        // ---------------- ZPL FONT SIZES ----------------
        // Keep the approved ZPL QA height at 32 dots. Narrow only the QA
        // characters to leave space after aligning its start with QR_X.
        // Font 0 stays the same; the extra-bold overprint is preserved.
        static final int ZPL_QA_FONT = 32;
        static final int ZPL_QA_WIDTH = 26;
        static final int ZPL_NAME_FONT = 40;
        static final int ZPL_SIZE_FONT = 40;

        // Keep unchanged for now.
        static final int ZPL_SKU_FONT = 30;
        static final int ZPL_REF_FONT = 30;

        // Existing one-dot duplicate print used to make ZPL text bolder.
        static final int ZPL_BOLD_OFFSET_X = 1;

        // Existing darkness.
        static final int ZPL_DARKNESS = 40;

        // ---------------- TSPL FONT IDS ----------------
        // DCode TSPL Font 4 is 24x32 dots per character, and clips a long
        // one-line QA code on a 60 mm label. Fixed Font 2 is 12x20 dots.
        // QA remains extra-bold through overlapping overprints below.
        // Other fields keep their established font IDs and appearance.
        static final String TSPL_QA_FONT = "2";
        static final String TSPL_NAME_FONT = "4";
        static final String TSPL_SIZE_FONT = "4";

        // Keep unchanged for now.
        static final String TSPL_SKU_FONT = "3";
        static final String TSPL_REF_FONT = "3";

        static final int TSPL_X_SCALE = 1;
        static final int TSPL_Y_SCALE = 1;

        // Fixed QA size, no automatic sizing or wrapping.
        // Font 2 stays narrow so the full code fits on one line.
        // Only enlarge the QA text vertically: 12 x 40 dots at 1x2.
        // Extra-bold overprinting, QR alignment and all other fields stay unchanged.
        static final int TSPL_QA_X_SCALE = 1;
        static final int TSPL_QA_Y_SCALE = 2;

        // Small visual enlargement / stronger weight for the fields that
        // should be more prominent. SKU and Ref Code do not use this.
        static final int TSPL_LARGE_TEXT_OFFSET_X = 1;
        static final int TSPL_LARGE_TEXT_OFFSET_Y = 1;

        // ---------------- QR SETTINGS ----------------
        // IMPORTANT: These match the current working QR setup.
        // Do not change unless the QR itself needs adjustment.
        static final int ZPL_QR_MODEL = 2;
        static final int ZPL_QR_MAGNIFICATION = 3;

        static final String TSPL_QR_ECC = "L";
        static final int TSPL_QR_CELL_SIZE = 4;
        static final int TSPL_QR_ROTATION = 0;
        static final int TSPL_QR_MODEL = 0;
    }

    // Handler bound to main Looper so we can post callback notifications on UI thread
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // SPP UUID for RFCOMM
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    public PrinterManager(@NonNull Context context, @NonNull Activity activity, @NonNull PrinterCallback callback) {
        this.context = context.getApplicationContext();
        this.activity = activity;
        this.callback = callback;

        btAdapter = BluetoothAdapter.getDefaultAdapter();
        if (btAdapter == null) {
            postError("Bluetooth hardware not available");
        }

        // Keep hardcoded languages only in memory. Do not write them into
        // SharedPreferences, because backend configuration must remain authoritative.
        loadHardcodedPrinterLanguages();
    }

    private void loadHardcodedPrinterLanguages() {
        hardcodedPrinterLanguages.put(normalizeMac("DC:0D:30:1F:65:20"), LANG_TSPL);
        hardcodedPrinterLanguages.put(normalizeMac("DC:0D:30:1F:65:BD"), LANG_TSPL);
        hardcodedPrinterLanguages.put(normalizeMac("DC:0D:30:1F:63:10"), LANG_TSPL);
        hardcodedPrinterLanguages.put(normalizeMac("DC:0D:30:1F:63:E7"), LANG_TSPL);
        hardcodedPrinterLanguages.put(normalizeMac("DC:0D:30:1F:62:F1"), LANG_TSPL);
        hardcodedPrinterLanguages.put(normalizeMac("00:32:04:81:17:45"), LANG_ZPL);
        hardcodedPrinterLanguages.put(normalizeMac("00:40:43:37:68:21"), LANG_ZPL);
        hardcodedPrinterLanguages.put(normalizeMac("C0:40:43:37:68:21"), LANG_ZPL);
        hardcodedPrinterLanguages.put(normalizeMac("00:42:18:85:58:42"), LANG_ZPL);
        hardcodedPrinterLanguages.put(normalizeMac("00:28:37:88:08:83"), LANG_ZPL);
        hardcodedPrinterLanguages.put(normalizeMac("00:19:00:74:06:10"), LANG_ZPL);
        hardcodedPrinterLanguages.put(normalizeMac("00:36:77:52:87:28"), LANG_ZPL);
        hardcodedPrinterLanguages.put(normalizeMac("00:15:72:40:15:70"), LANG_ZPL);
        hardcodedPrinterLanguages.put(normalizeMac("44:B7:D0:2B:FC:D6"), LANG_AUTO);

        Log.i("PRINTER", "Hardcoded printer fallback map loaded in memory.");
    }

    /**
     * Connect using saved MAC in PrefHelper.
     * Behavior:
     * - check allowed MACs (reject if not allowed)
     * - resolve language from API cache or hardcoded fallback
     * - if ZPL: try zpSDK.ConnectPrinter(mac) then fallback to native RFCOMM
     * - if TSPL/ESC_POS/AUTO: use native RFCOMM
     *
     * This method is synchronous (blocks while attempting a connection) and posts callbacks on UI thread.
     */
    @SuppressLint("MissingPermission")
    public void connectBluetooth() {
        String macAddress = PrefHelper.getPrinterMac(context);
        Log.d("PRINTER", "connectBluetooth: saved MAC = " + macAddress);
        Log.d("PRINTER", "connectBluetooth: all prefs =>\n" + PrefHelper.dumpAllPrefs(context));

        if (TextUtils.isEmpty(macAddress)) {
            postError("No saved printer found. Please save printer MAC first.");
            return;
        }

        // ---------- CHECK IF PRINTER IS ALLOWED ----------
        if (!isMacAllowed(macAddress)) {
            postError("Printer not supported. This app works only with approved printers.");
            Log.e("PRINTER", "Blocked unsupported printer MAC: " + macAddress);
            return;
        }
        // --------------------------------------------------

        if (btAdapter == null) {
            postError("Bluetooth hardware not available");
            return;
        }

        if (!ensureBluetoothPermissions()) {
            return;
        }

        if (!btAdapter.isEnabled()) {
            postError("Bluetooth is disabled. Please enable Bluetooth.");
            return;
        }

        BluetoothDevice device;
        try {
            device = btAdapter.getRemoteDevice(macAddress);
        } catch (IllegalArgumentException e) {
            postError("Saved printer not found: " + e.getMessage());
            return;
        }

        // Backend language is used when cached printers exist. Otherwise the
        // hardcoded fallback language for this MAC is used.
        String lang = resolvePrinterLanguage(macAddress);

        boolean connected = false;
        String info = macAddress;

        // If ZPL, first try vendor SDK (zpSDK), because your project may expect that for some printers
        if (LANG_ZPL.equals(lang)) {
            try {
                boolean ok = BluetoothSocket.getInstance().ConnectPrinter(macAddress);
                if (ok) {
                    usingSdk = true;
                    currentConnection = ConnectionType.BLUETOOTH;
                    isConnected = true;
                    deviceInfo = device.getName() != null ? device.getName() : macAddress;
                    postConnected("Bluetooth (SDK): " + deviceInfo);
                    Log.i("PRINTER", "Connected via zpSDK to " + macAddress);
                    return; // done
                } else {
                    Log.w("PRINTER", "zpSDK ConnectPrinter returned false, will try native RFCOMM fallback");
                }
            } catch (Throwable t) {
                Log.w("PRINTER", "zpSDK ConnectPrinter threw: " + t.getMessage(), t);
            }
        }

        // Otherwise (TSPL/ESC/AUTO) or if SDK failed, try native RFCOMM
        try {
            connected = nativeConnect(device);
            if (connected) {
                usingSdk = false;
                currentConnection = ConnectionType.BLUETOOTH;
                isConnected = true;
                deviceInfo = device.getName() != null ? device.getName() : macAddress;
                postConnected("Bluetooth (RFCOMM): " + deviceInfo);
                Log.i("PRINTER", "Connected via native RFCOMM to " + macAddress);
            } else {
                isConnected = false;
                currentConnection = ConnectionType.NONE;
                Log.e("PRINTER", "Native RFCOMM connect returned false");
                postError("Failed to connect to printer (native RFCOMM).");
            }
        } catch (Exception e) {
            isConnected = false;
            currentConnection = ConnectionType.NONE;
            Log.e("PRINTER", "Native RFCOMM connect failed: " + e.getMessage(), e);
            postError("Failed to connect to printer: " + e.getClass().getSimpleName() + " " + e.getMessage());
        }
    }

    /** Disconnect both SDK socket and native socket if connected */
    public void disconnect() {
        if (usingSdk) {
            try {
                BluetoothSocket.getInstance().disconnect();
            } catch (Exception ignored) {}
            usingSdk = false;
        }
        if (nativeSocket != null) {
            try {
                nativeSocket.close();
            } catch (Exception ignored) {}
            nativeSocket = null;
        }
        currentConnection = ConnectionType.NONE;
        isConnected = false;
        deviceInfo = "";
        postDisconnected();
    }

    /* ---------------- printing API ---------------- */

    /**
     * Generic print method ? chooses encoding and transport based on saved language for MAC.
     * If using SDK, writes via SDK. Otherwise writes to native RFCOMM OutputStream.
     */
    public void printText(@NonNull String text) {
        if (!ensureConnected()) return;

        new Thread(() -> {
            String mac = PrefHelper.getPrinterMac(context);
            String lang = resolvePrinterLanguage(mac);

            String charset = charsetForLang(lang);

            try {
                byte[] data;
                try {
                    data = text.getBytes(charset);
                } catch (UnsupportedEncodingException uex) {
                    Log.w("PRINTER", "Unsupported charset " + charset + ", fallback to UTF-8", uex);
                    data = text.getBytes(DEFAULT_CHARSET_ZPL);
                }

                if (usingSdk) {
                    // Use vendor SDK Write
                    try {
                        BluetoothSocket.getInstance().Write(data);
                    } catch (Throwable t) {
                        Log.e("PRINTER", "SDK Write failed", t);
                        postError("SDK Write failed: " + t.getMessage());
                        return;
                    }
                } else {
                    // native RFCOMM
                    if (nativeSocket == null) {
                        postError("Native bluetooth socket is null");
                        return;
                    }
                    OutputStream os = nativeSocket.getOutputStream();
                    os.write(data);
                    os.flush();
                }

                // short pause to allow printer to finish
                try { Thread.sleep(200); } catch (InterruptedException ignored) {}
                postPrintSuccess();
            } catch (Exception e) {
                Log.e("PRINTER", "Print failed", e);
                postError("Print failed: " + e.getMessage());
            }
        }).start();
    }

    /**
     * Print product label. Chooses generator based on saved language for MAC.
     */
    public void printProductLabel(String qaCode, String productName, String size, String stage, String status, String sku, String referenceCode) {
        if (!ensureConnected()) return;

        String mac = PrefHelper.getPrinterMac(context);
        String lang = resolvePrinterLanguage(mac);

        if (LANG_TSPL.equals(lang)) {
            String tspl = generateProductLabelTSPL(qaCode, productName, size, stage, status, sku, referenceCode);
            printText(tspl);
        } else if (LANG_ESC.equals(lang)) {
            String esc = generateProductLabelEscPos(qaCode, productName, size, stage, status, sku, referenceCode);
            printText(esc);
        } else { // default ZPL
            String zpl = generateProductLabelZPL(qaCode, productName, size, stage, status, sku, referenceCode);
            printText(zpl);
        }
    }

    public void checkPrinterStatus() {
        if (!ensureConnected()) return;

        // If using SDK try existing status command, otherwise attempt a generic status (may not be supported)
        if (usingSdk) {
            byte[] statusCmd = new byte[]{0x1d, (byte) 0x99, 0x00, 0x00};
            printBytes(statusCmd);
        } else {
            // TSPL: send "~HS" for host status (not standardized on all printers) ? keep simple: no-op or custom impl
            try {
                String mac = PrefHelper.getPrinterMac(context);
                String lang = resolvePrinterLanguage(mac);
                if (LANG_TSPL.equals(lang)) {
                    printText("~HS\n");
                } else {
                    printText("\u001B" + "v"); // placeholder ESC sequence
                }
            } catch (Exception e) {
                postError("Status check not supported: " + e.getMessage());
            }
        }
    }

    private boolean ensureConnected() {
        if (!isConnected || currentConnection != ConnectionType.BLUETOOTH) {
            postError("Printer not connected (Bluetooth)");
            return false;
        }
        return true;
    }

    private void printBytes(byte[] bytes) {
        if (bytes == null) return;
        if (!ensureConnected()) return;

        if (usingSdk) {
            try {
                BluetoothSocket.getInstance().Write(bytes);
            } catch (Throwable t) {
                postError("SDK Write failed: " + t.getMessage());
            }
        } else {
            try {
                if (nativeSocket == null) {
                    postError("Native socket null");
                    return;
                }
                OutputStream os = nativeSocket.getOutputStream();
                os.write(bytes);
                os.flush();
            } catch (Exception e) {
                postError("Native write failed: " + e.getMessage());
            }
        }
    }

    /* ---------------- Label generators ---------------- */

    /**
     * ZPL generator.
     *
     * Layout rules:
     * - QA code starts close to the left edge and is the largest text.
     * - QA is intentionally kept on one line, with a fixed font.
     * - Existing conditional wrap support remains inactive with MAX_VALUE.
     * - Product name can also wrap to a second line.
     * - QR content always contains the complete original QA code.
     */
    private String generateProductLabelZPL(
            String qaCode,
            String productName,
            String size,
            String stage,
            String status,
            String sku,
            String referenceCode
    ) {
        qaCode = safeLabelText(qaCode);
        productName = safeLabelText(productName);
        size = safeLabelText(size);
        sku = safeLabelText(sku);
        referenceCode = safeLabelText(referenceCode);

        // ---------------- QA WRAPPING ----------------
        String[] qaLines = splitQaCode(
                qaCode,
                ProductLabelConfig.QA_MAX_CHARS_PER_LINE
        );

        String qaLine1 = qaLines[0];
        String qaLine2 = qaLines[1];
        boolean qaWrapped = !qaLine2.isEmpty();

        // ---------------- NAME WRAPPING ----------------
        String[] nameLines = splitProductName(
                productName,
                ProductLabelConfig.NAME_MAX_CHARS_PER_LINE
        );

        String nameLine1 = nameLines[0];
        String nameLine2 = nameLines[1];
        boolean nameWrapped = !nameLine2.isEmpty();

        // If QA uses two lines, the entire content block moves down.
        int contentShiftY = qaWrapped
                ? ProductLabelConfig.QA_WRAPPED_CONTENT_SHIFT_Y
                : 0;

        int qrY = ProductLabelConfig.QR_Y + contentShiftY;
        int nameY = ProductLabelConfig.NAME_Y + contentShiftY;
        int nameSecondLineY = ProductLabelConfig.NAME_SECOND_LINE_Y + contentShiftY;

        int sizeY = (nameWrapped
                ? ProductLabelConfig.WRAPPED_SIZE_Y
                : ProductLabelConfig.SIZE_Y) + contentShiftY;

        int skuY = (nameWrapped
                ? ProductLabelConfig.WRAPPED_SKU_Y
                : ProductLabelConfig.SKU_Y) + contentShiftY;

        int refY = (nameWrapped
                ? ProductLabelConfig.WRAPPED_REF_Y
                : ProductLabelConfig.REF_Y) + contentShiftY;

        StringBuilder zpl = new StringBuilder();

        zpl.append("^XA");
        zpl.append("^MD").append(ProductLabelConfig.ZPL_DARKNESS);

        // ================= QA CODE =================
        appendZplExtraBoldQaText(
                zpl,
                ProductLabelConfig.QA_X,
                ProductLabelConfig.QA_Y,
                qaLine1
        );

        if (qaWrapped) {
            appendZplExtraBoldQaText(
                    zpl,
                    ProductLabelConfig.QA_X,
                    ProductLabelConfig.QA_SECOND_LINE_Y,
                    qaLine2
            );
        }

        // ================= QR CODE =================
        // QR size / data format remains unchanged.
        zpl.append("^FO")
                .append(ProductLabelConfig.QR_X)
                .append(",")
                .append(qrY)
                .append("^BQN,")
                .append(ProductLabelConfig.ZPL_QR_MODEL)
                .append(",")
                .append(ProductLabelConfig.ZPL_QR_MAGNIFICATION)
                .append("^FDQA,")
                .append(escapeZpl(qaCode))
                .append("^FS");

        // ================= NAME =================
        appendZplBoldText(
                zpl,
                ProductLabelConfig.TEXT_X,
                nameY,
                ProductLabelConfig.ZPL_NAME_FONT,
                "Name: " + nameLine1
        );

        if (nameWrapped) {
            appendZplBoldText(
                    zpl,
                    ProductLabelConfig.NAME_SECOND_LINE_X,
                    nameSecondLineY,
                    ProductLabelConfig.ZPL_NAME_FONT,
                    nameLine2
            );
        }

        // ================= SIZE =================
        appendZplBoldText(
                zpl,
                ProductLabelConfig.TEXT_X,
                sizeY,
                ProductLabelConfig.ZPL_SIZE_FONT,
                "Size: " + size
        );

        // ================= SKU =================
        appendZplBoldText(
                zpl,
                ProductLabelConfig.TEXT_X,
                skuY,
                ProductLabelConfig.ZPL_SKU_FONT,
                "SKU: " + sku
        );

        // ================= REF CODE =================
        appendZplBoldText(
                zpl,
                ProductLabelConfig.TEXT_X,
                refY,
                ProductLabelConfig.ZPL_REF_FONT,
                "Ref Code: " + referenceCode
        );

        zpl.append("^XZ");

        return zpl.toString();
    }

    /**
     * Prints ZPL text twice with a one-dot horizontal offset
     * to preserve the existing bold appearance.
     */
    private void appendZplBoldText(
            StringBuilder sb,
            int x,
            int y,
            int fontSize,
            String text
    ) {
        appendZplText(sb, x, y, fontSize, text);

        appendZplText(
                sb,
                x + ProductLabelConfig.ZPL_BOLD_OFFSET_X,
                y,
                fontSize,
                text
        );
    }

    /**
     * QA only: fixed 32-dot high Font 0, slightly narrower for a single line.
     * Overprint keeps the QA extra-bold without touching other ZPL fields.
     */
    private void appendZplExtraBoldQaText(StringBuilder sb, int x, int y, String text) {
        appendZplQaText(sb, x, y, text);
        appendZplQaText(sb, x + ProductLabelConfig.ZPL_BOLD_OFFSET_X, y, text);
        appendZplQaText(sb, x, y + 1, text);
        appendZplQaText(sb, x + ProductLabelConfig.ZPL_BOLD_OFFSET_X, y + 1, text);
    }

    private void appendZplQaText(StringBuilder sb, int x, int y, String text) {
        sb.append("^FO")
                .append(x)
                .append(",")
                .append(y)
                .append("^A0N,")
                .append(ProductLabelConfig.ZPL_QA_FONT)
                .append(",")
                .append(ProductLabelConfig.ZPL_QA_WIDTH)
                .append("^FD")
                .append(escapeZpl(text))
                .append("^FS");
    }

    private void appendZplText(
            StringBuilder sb,
            int x,
            int y,
            int fontSize,
            String text
    ) {
        sb.append("^FO")
                .append(x)
                .append(",")
                .append(y)
                .append("^A0N,")
                .append(fontSize)
                .append(",")
                .append(fontSize)
                .append("^FD")
                .append(escapeZpl(text))
                .append("^FS");
    }

    /**
     * TSPL generator.
     *
     * Uses the same wrapping and vertical-layout behavior as ZPL.
     */
    private String generateProductLabelTSPL(
            String qaCode,
            String productName,
            String size,
            String stage,
            String status,
            String sku,
            String referenceCode
    ) {
        qaCode = safeLabelText(qaCode);
        productName = safeLabelText(productName);
        size = safeLabelText(size);
        sku = safeLabelText(sku);
        referenceCode = safeLabelText(referenceCode);

        // ---------------- QA WRAPPING ----------------
        String[] qaLines = splitQaCode(
                qaCode,
                ProductLabelConfig.QA_MAX_CHARS_PER_LINE
        );

        String qaLine1 = qaLines[0];
        String qaLine2 = qaLines[1];
        boolean qaWrapped = !qaLine2.isEmpty();

        // ---------------- NAME WRAPPING ----------------
        String[] nameLines = splitProductName(
                productName,
                ProductLabelConfig.NAME_MAX_CHARS_PER_LINE
        );

        String nameLine1 = nameLines[0];
        String nameLine2 = nameLines[1];
        boolean nameWrapped = !nameLine2.isEmpty();

        int contentShiftY = qaWrapped
                ? ProductLabelConfig.QA_WRAPPED_CONTENT_SHIFT_Y
                : 0;

        int qrY = ProductLabelConfig.QR_Y + contentShiftY;
        int nameY = ProductLabelConfig.NAME_Y + contentShiftY;
        int nameSecondLineY = ProductLabelConfig.NAME_SECOND_LINE_Y + contentShiftY;

        int sizeY = (nameWrapped
                ? ProductLabelConfig.WRAPPED_SIZE_Y
                : ProductLabelConfig.SIZE_Y) + contentShiftY;

        int skuY = (nameWrapped
                ? ProductLabelConfig.WRAPPED_SKU_Y
                : ProductLabelConfig.SKU_Y) + contentShiftY;

        int refY = (nameWrapped
                ? ProductLabelConfig.WRAPPED_REF_Y
                : ProductLabelConfig.REF_Y) + contentShiftY;

        StringBuilder sb = new StringBuilder();

        // ================= LABEL SETUP =================
        sb.append("SIZE ")
                .append(ProductLabelConfig.LABEL_WIDTH_MM)
                .append(" mm,")
                .append(ProductLabelConfig.LABEL_HEIGHT_MM)
                .append(" mm\r\n");

        sb.append("GAP ")
                .append(ProductLabelConfig.LABEL_GAP_MM)
                .append(" mm,0 mm\r\n");

        sb.append("DIRECTION 0,0\r\n");
        sb.append("REFERENCE 0,0\r\n");
        sb.append("CLS\r\n");

        // ================= QA CODE =================
        // Single-line QA can use the larger Y scale.
        // Wrapped QA uses scale 1 vertically so two large lines fit cleanly.
        int qaYScale = qaWrapped
                ? 1
                : ProductLabelConfig.TSPL_QA_Y_SCALE;

        appendTsplScaledEmphasizedText(
                sb,
                ProductLabelConfig.QA_X,
                ProductLabelConfig.QA_Y,
                ProductLabelConfig.TSPL_QA_FONT,
                ProductLabelConfig.TSPL_QA_X_SCALE,
                qaYScale,
                qaLine1
        );

        if (qaWrapped) {
            appendTsplScaledEmphasizedText(
                    sb,
                    ProductLabelConfig.QA_X,
                    ProductLabelConfig.QA_SECOND_LINE_Y,
                    ProductLabelConfig.TSPL_QA_FONT,
                    ProductLabelConfig.TSPL_QA_X_SCALE,
                    1,
                    qaLine2
            );
        }

        // ================= QR CODE =================
        // QR size / encoded value remains unchanged.
        sb.append("QRCODE ")
                .append(ProductLabelConfig.QR_X)
                .append(",")
                .append(qrY)
                .append(",")
                .append(ProductLabelConfig.TSPL_QR_ECC)
                .append(",")
                .append(ProductLabelConfig.TSPL_QR_CELL_SIZE)
                .append(",")
                .append(ProductLabelConfig.TSPL_QR_ROTATION)
                .append(",")
                .append(ProductLabelConfig.TSPL_QR_MODEL)
                .append(",\"QA,")
                .append(escapeTspl(qaCode))
                .append("\"\r\n");

        // ================= NAME =================
        appendTsplEmphasizedText(
                sb,
                ProductLabelConfig.TEXT_X,
                nameY,
                ProductLabelConfig.TSPL_NAME_FONT,
                "Name: " + nameLine1
        );

        if (nameWrapped) {
            appendTsplEmphasizedText(
                    sb,
                    ProductLabelConfig.NAME_SECOND_LINE_X,
                    nameSecondLineY,
                    ProductLabelConfig.TSPL_NAME_FONT,
                    nameLine2
            );
        }

        // ================= SIZE =================
        appendTsplEmphasizedText(
                sb,
                ProductLabelConfig.TEXT_X,
                sizeY,
                ProductLabelConfig.TSPL_SIZE_FONT,
                "Size: " + size
        );

        // ================= SKU =================
        // Keep the same font size, but emphasize the full line uniformly
        // so "SKU:" and the SKU value have the same visual weight.
        appendTsplEmphasizedText(
                sb,
                ProductLabelConfig.TEXT_X,
                skuY,
                ProductLabelConfig.TSPL_SKU_FONT,
                "SKU: " + sku
        );

        // ================= REF CODE =================
        appendTsplText(
                sb,
                ProductLabelConfig.TEXT_X,
                refY,
                ProductLabelConfig.TSPL_REF_FONT,
                "Ref Code: " + referenceCode
        );

        sb.append("PRINT 1\r\n");

        return sb.toString();
    }

    /**
     * TSPL text with field-specific X/Y scaling.
     */
    private void appendTsplScaledText(
            StringBuilder sb,
            int x,
            int y,
            String font,
            int xScale,
            int yScale,
            String text
    ) {
        sb.append("TEXT ")
                .append(x)
                .append(",")
                .append(y)
                .append(",\"")
                .append(font)
                .append("\",0,")
                .append(xScale)
                .append(",")
                .append(yScale)
                .append(",\"")
                .append(escapeTspl(text))
                .append("\"\r\n");
    }

    private void appendTsplScaledEmphasizedText(
            StringBuilder sb,
            int x,
            int y,
            String font,
            int xScale,
            int yScale,
            String text
    ) {
        appendTsplScaledText(
                sb,
                x,
                y,
                font,
                xScale,
                yScale,
                text
        );

        appendTsplScaledText(
                sb,
                x + ProductLabelConfig.TSPL_LARGE_TEXT_OFFSET_X,
                y,
                font,
                xScale,
                yScale,
                text
        );

        // QA only: strengthen the smaller DCode built-in font in both
        // axes. Normal Name/Size/SKU/Ref text helpers remain unchanged.
        appendTsplScaledText(
                sb,
                x,
                y + ProductLabelConfig.TSPL_LARGE_TEXT_OFFSET_Y,
                font,
                xScale,
                yScale,
                text
        );
        appendTsplScaledText(
                sb,
                x + ProductLabelConfig.TSPL_LARGE_TEXT_OFFSET_X,
                y + ProductLabelConfig.TSPL_LARGE_TEXT_OFFSET_Y,
                font,
                xScale,
                yScale,
                text
        );
    }

    /**
     * Slightly strengthens selected TSPL text without changing
     * its configured font size.
     */
    private void appendTsplEmphasizedText(
            StringBuilder sb,
            int x,
            int y,
            String font,
            String text
    ) {
        appendTsplText(sb, x, y, font, text);

        appendTsplText(
                sb,
                x + ProductLabelConfig.TSPL_LARGE_TEXT_OFFSET_X,
                y,
                font,
                text
        );

        appendTsplText(
                sb,
                x,
                y + ProductLabelConfig.TSPL_LARGE_TEXT_OFFSET_Y,
                font,
                text
        );
    }

    private void appendTsplText(
            StringBuilder sb,
            int x,
            int y,
            String font,
            String text
    ) {
        sb.append("TEXT ")
                .append(x)
                .append(",")
                .append(y)
                .append(",\"")
                .append(font)
                .append("\",0,")
                .append(ProductLabelConfig.TSPL_X_SCALE)
                .append(",")
                .append(ProductLabelConfig.TSPL_Y_SCALE)
                .append(",\"")
                .append(escapeTspl(text))
                .append("\"\r\n");
    }

    /**
     * Splits a long QA code into at most two lines.
     *
     * If possible, the first line breaks immediately after a hyphen,
     * which keeps codes visually readable:
     *
     * LUP-78X72X8-202202644GGG-
     * EXTRA1234567890
     *
     * QR data still uses the complete unmodified QA code.
     */
    private String[] splitQaCode(String text, int maxCharsPerLine) {
        text = safeLabelText(text)
                .trim()
                .replace("\r", "")
                .replace("\n", "");

        if (text.isEmpty()) {
            return new String[]{"", ""};
        }

        if (text.length() <= maxCharsPerLine) {
            return new String[]{text, ""};
        }

        int hyphenPosition = text.lastIndexOf('-', maxCharsPerLine);

        int breakPosition;

        // Keep the hyphen at the end of line 1 when a sensible
        // separator exists near the wrapping point.
        if (hyphenPosition > 0) {
            breakPosition = hyphenPosition + 1;
        } else {
            breakPosition = Math.min(maxCharsPerLine, text.length());
        }

        String line1 = text.substring(0, breakPosition).trim();
        String line2 = text.substring(breakPosition).trim();

        return new String[]{line1, line2};
    }

    /**
     * Splits a product name into at most two lines.
     */
    private String[] splitProductName(String text, int maxCharsPerLine) {
        text = safeLabelText(text).trim().replaceAll("\\s+", " ");

        if (text.isEmpty()) {
            return new String[]{"", ""};
        }

        if (text.length() <= maxCharsPerLine) {
            return new String[]{text, ""};
        }

        int breakPosition = text.lastIndexOf(' ', maxCharsPerLine);

        if (breakPosition <= 0) {
            breakPosition = Math.min(maxCharsPerLine, text.length());
        }

        String line1 = text.substring(0, breakPosition).trim();
        String line2 = text.substring(breakPosition).trim();

        return new String[]{line1, line2};
    }

    private String safeLabelText(String text) {
        return text == null ? "" : text;
    }

    private String escapeZpl(String s) {
        if (s == null) return "";
        return s.replace("\r", "").replace("\n", " ");
    }

    private String escapeTspl(String s) {
        if (s == null) return "";
        return s.replace("\r", "").replace("\n", " ");
    }


    /**
     * ESC/POS simple generator (receipt-style). If you need advanced image or barcode printing,
     * implement accordingly for your ESC/POS printer model.
     */
    private String generateProductLabelEscPos(String qaCode, String productName, String size, String stage, String status, String sku, String referenceCode) {
        StringBuilder sb = new StringBuilder();
        sb.append(productName == null ? "" : productName).append("\n");
        sb.append("QA: ").append(qaCode == null ? "" : qaCode).append("\n");
        sb.append("Size: ").append(size == null ? "" : size).append("\n");
        sb.append("SKU: ").append(sku == null ? "" : sku).append("\n");
        sb.append("Ref: ").append(referenceCode == null ? "" : referenceCode).append("\n\n");
        sb.append("\n\n");
        return sb.toString();
    }

    /* ---------------- native RFCOMM connect/disconnect helpers ---------------- */

    /**
     * Try native RFCOMM connect to device. Returns true if connected (nativeSocket set).
     */
    @SuppressLint("MissingPermission")
    private boolean nativeConnect(BluetoothDevice device) throws IOException {
        if (device == null) return false;

        if (!hasBluetoothPermissions()) {
            throw new SecurityException("Bluetooth permission not granted");
        }

        // close any existing native socket
        if (nativeSocket != null) {
            try { nativeSocket.close(); } catch (Exception ignored) {}
            nativeSocket = null;
        }

        // create socket and connect
        android.bluetooth.BluetoothSocket sock = null;
        try {
            sock = device.createRfcommSocketToServiceRecord(SPP_UUID);
            // cancel discovery for faster connection
            if (btAdapter != null) {
                try { btAdapter.cancelDiscovery(); } catch (Exception ignored) {}
            }
            sock.connect(); // blocking
            nativeSocket = sock;
            return true;
        } catch (IOException ioe) {
            // some devices require reflection fallback to createInsecureRfcommSocket or createRfcommSocket via reflection
            Log.w("PRINTER", "nativeConnect initial connect failed, trying reflection fallback: " + ioe.getMessage());
            try {
                // fallback: try createRfcommSocket via reflection (older workaround)
                java.lang.reflect.Method m = device.getClass().getMethod("createRfcommSocket", new Class[]{int.class});
                Object fallbackSock = m.invoke(device, 1);
                if (fallbackSock instanceof android.bluetooth.BluetoothSocket) {
                    sock = (android.bluetooth.BluetoothSocket) fallbackSock;
                    sock.connect();
                    nativeSocket = sock;
                    return true;
                }
            } catch (Exception ex) {
                Log.w("PRINTER", "reflection fallback failed: " + ex.getMessage());
            }
            // ensure closed
            if (sock != null) try { sock.close(); } catch (Exception ignored) {}
            throw ioe; // rethrow original
        }
    }

    /* ---------------- utility helpers ---------------- */

    /**
     * Android 12 (API 31) and above require runtime permission before connecting
     * to a paired Bluetooth printer or cancelling Bluetooth discovery.
     */
    private boolean hasBluetoothPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }

        boolean connectGranted = ActivityCompat.checkSelfPermission(
                activity,
                Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED;

        boolean scanGranted = ActivityCompat.checkSelfPermission(
                activity,
                Manifest.permission.BLUETOOTH_SCAN
        ) == PackageManager.PERMISSION_GRANTED;

        return connectGranted && scanGranted;
    }

    private boolean ensureBluetoothPermissions() {
        if (hasBluetoothPermissions()) {
            return true;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            mainHandler.post(() -> {
                if (!activity.isFinishing()) {
                    ActivityCompat.requestPermissions(
                            activity,
                            new String[]{
                                    Manifest.permission.BLUETOOTH_CONNECT,
                                    Manifest.permission.BLUETOOTH_SCAN
                            },
                            REQUEST_BLUETOOTH_PERMISSIONS
                    );
                }
            });
        }

        postError("Bluetooth permission is required. Allow it, then connect again.");
        return false;
    }

    private String charsetForLang(String lang) {
        if (LANG_TSPL.equals(lang)) return DEFAULT_CHARSET_TSPL;
        if (LANG_ESC.equals(lang)) return DEFAULT_CHARSET_ESC;
        // default to UTF-8 for ZPL and others
        return DEFAULT_CHARSET_ZPL;
    }

    /**
     * Resolves printer language using the same configuration priority as MAC approval:
     * cached backend configuration first, then hardcoded fallback configuration.
     */
    private String resolvePrinterLanguage(String mac) {
        try {
            if (PrefHelper.hasSavedPrinters(context)) {
                String apiLanguage = PrefHelper.getPrinterLanguageForMac(context, mac);
                String normalizedLanguage = normalizePrinterLanguage(apiLanguage);
                Log.d(
                        "PRINTER",
                        "Language from cached backend configuration for " + mac
                                + " = " + normalizedLanguage
                );
                return normalizedLanguage;
            }
        } catch (Throwable t) {
            Log.w("PRINTER", "Could not resolve cached API printer language: " + t.getMessage());
        }

        String hardcodedLanguage = hardcodedPrinterLanguages.get(normalizeMac(mac));
        if (!TextUtils.isEmpty(hardcodedLanguage)) {
            Log.d(
                    "PRINTER",
                    "Language from hardcoded fallback for " + mac + " = " + hardcodedLanguage
            );
            return normalizePrinterLanguage(hardcodedLanguage);
        }

        try {
            return normalizePrinterLanguage(PrefHelper.getPrinterLanguageGlobal(context));
        } catch (Throwable ignored) {
            return LANG_AUTO;
        }
    }

    private String normalizePrinterLanguage(String language) {
        if (TextUtils.isEmpty(language)) return LANG_AUTO;

        String normalized = language.trim().toUpperCase(Locale.US);
        if ("ESC-POS".equals(normalized)
                || "ESC/POS".equals(normalized)
                || "ESCPOS".equals(normalized)) {
            return LANG_ESC;
        }

        if (LANG_ZPL.equals(normalized)
                || LANG_TSPL.equals(normalized)
                || LANG_ESC.equals(normalized)) {
            return normalized;
        }

        return LANG_AUTO;
    }

    private String normalizeMac(String mac) {
        if (mac == null) return "";
        return mac.replace(":", "")
                .replace("-", "")
                .replaceAll("\\s+", "")
                .trim()
                .toUpperCase(Locale.US);
    }

    /**
     * Approval priority:
     * 1. If a valid cached API list exists, only MACs in that list are approved.
     * 2. If no cached API list exists, use the original hardcoded MAC list.
     */
    private boolean isMacAllowed(String mac) {
        String m = normalizeMac(mac);
        if (TextUtils.isEmpty(m)) return false;

        try {
            if (PrefHelper.hasSavedPrinters(context)) {
                boolean allowedByApi = PrefHelper.isSavedPrinterAllowed(context, mac);
                Log.i(
                        "PRINTER",
                        "MAC approval source=API_CACHE, mac=" + mac + ", allowed=" + allowedByApi
                );
                return allowedByApi;
            }
        } catch (Throwable t) {
            Log.w("PRINTER", "Could not read API printer cache; checking hardcoded fallback: "
                    + t.getMessage());
        }

        for (String allowed : ALLOWED_MACS) {
            if (normalizeMac(allowed).equals(m)) {
                Log.i("PRINTER", "MAC approval source=HARDCODED_FALLBACK, mac=" + mac);
                return true;
            }
        }

        Log.w("PRINTER", "MAC not found in hardcoded fallback list: " + mac);
        return false;
    }

    /* ---------------- main-thread callback helpers ---------------- */

    private void postConnected(final String info) {
        mainHandler.post(() -> {
            try { callback.onPrinterConnected(info); } catch (Exception ignored) {}
        });
    }

    private void postDisconnected() {
        mainHandler.post(() -> {
            try { callback.onPrinterDisconnected(); } catch (Exception ignored) {}
        });
    }

    private void postPrintSuccess() {
        mainHandler.post(() -> {
            try { callback.onPrintSuccess(); } catch (Exception ignored) {}
        });
    }

    private void postError(final String err) {
        mainHandler.post(() -> {
            try { callback.onPrintError(err); } catch (Exception ignored) {}
        });
    }

    /* ---------------- getters ---------------- */

    public boolean isConnected() {
        return isConnected;
    }

    public ConnectionType getCurrentConnection() {
        return currentConnection;
    }

    public String getDeviceInfo() {
        return deviceInfo;
    }
}