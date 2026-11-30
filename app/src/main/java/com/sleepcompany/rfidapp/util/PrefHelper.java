package com.sleepcompany.rfidapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.seuic.uhf.UHFService;
import com.sleepcompany.rfidapp.network.LoginResponse;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;

public class PrefHelper {
    private static final String TAG = "PrefHelper";
    public static final String PREFS_NAME = "app_prefs";

    // Public keys
    public static final String KEY_PRINTER_MAC = "printer_mac";
    public static final String KEY_RFID_POWER = "rfid_power";

    // Printer configuration and language keys
    private static final String KEY_PRINTERS_JSON = "api_printers_json";
    private static final String KEY_PRINTERS_SAVED_AT = "api_printers_saved_at";
    private static final String KEY_PRINTER_LANGUAGE_GLOBAL = "printer_language_global";
    private static final String KEY_PRINTER_LANGUAGE_MAP = "printer_language_map";

    // Login keys
    public static final String KEY_REMEMBER = "remember_me";
    public static final String KEY_SAVED_USER = "saved_user";
    public static final String KEY_SAVED_PASS = "saved_pass";
    private static final String KEY_PERMISSIONS_JSON = "permissions_json";

    // Allowed stage cache
    private static final String KEY_ALLOWED_STAGES = "allowed_stages";

    // Device license verification
    private static final String KEY_LICENSE_VERIFIED = "license_verified";
    private static final String KEY_LICENSE_KEY = "license_key";
    private static final String KEY_LICENSE_END_DATE = "license_end_date";

    // User info for drawer header
    private static final String KEY_USER_NAME = "header_user_name";
    private static final String KEY_WORKING_STAGE = "header_working_stage";

    private static final Gson GSON = new Gson();

    // ---------------- Selected printer ----------------

    public static void savePrinterMac(Context context, String mac) {
        if (mac == null || mac.trim().isEmpty()) {
            clearPrinterMac(context);
            return;
        }

        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_PRINTER_MAC, canonicalizeMac(mac)).apply();
    }

    public static String getPrinterMac(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_PRINTER_MAC, null);
    }

    public static void clearPrinterMac(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().remove(KEY_PRINTER_MAC).apply();
    }

    // ---------------- Backend printer cache ----------------

    /**
     * Saves a non-empty printer list returned by the login API.
     *
     * An empty, null, or invalid list is deliberately ignored so a temporary
     * backend problem cannot erase a previously working offline printer cache.
     *
     * @return true when at least one valid printer was saved.
     */
    public static boolean savePrinters(
            Context context,
            List<LoginResponse.LoginData.Printer> printers
    ) {
        List<LoginResponse.LoginData.Printer> validPrinters = sanitizePrinters(printers);

        if (validPrinters.isEmpty()) {
            Log.w(TAG, "Printer API list is empty or invalid; keeping existing cache");
            return false;
        }

        JSONObject languageMap = new JSONObject();
        for (LoginResponse.LoginData.Printer printer : validPrinters) {
            try {
                languageMap.put(
                        canonicalizeMac(printer.getPrinterMacAddress()),
                        normalizeLanguage(printer.getPrinterLanguage())
                );
            } catch (Exception e) {
                Log.w(TAG, "Could not cache printer language: " + e.getMessage());
            }
        }

        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString(KEY_PRINTERS_JSON, GSON.toJson(validPrinters))
                .putLong(KEY_PRINTERS_SAVED_AT, System.currentTimeMillis())
                .putString(KEY_PRINTER_LANGUAGE_MAP, languageMap.toString())
                .apply();

        Log.i(TAG, "Saved " + validPrinters.size() + " printer(s) from login API");
        return true;
    }

    /**
     * Returns the last valid printer list saved from the login API.
     * Returns an empty list when nothing has been cached or the cache is invalid.
     */
    public static List<LoginResponse.LoginData.Printer> getSavedPrinters(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_PRINTERS_JSON, null);

        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<>();
        }

        try {
            Type type = new TypeToken<List<LoginResponse.LoginData.Printer>>() {}.getType();
            List<LoginResponse.LoginData.Printer> printers = GSON.fromJson(json, type);
            return sanitizePrinters(printers);
        } catch (Exception e) {
            Log.w(TAG, "Could not read saved printers: " + e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    public static boolean hasSavedPrinters(Context context) {
        return !getSavedPrinters(context).isEmpty();
    }

    public static long getPrinterConfigSavedAt(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getLong(KEY_PRINTERS_SAVED_AT, 0L);
    }

    /**
     * Finds a cached API printer using format-insensitive MAC comparison.
     */
    public static LoginResponse.LoginData.Printer findPrinterByMac(Context context, String mac) {
        String wantedMac = normalizeMac(mac);
        if (!isValidNormalizedMac(wantedMac)) return null;

        for (LoginResponse.LoginData.Printer printer : getSavedPrinters(context)) {
            if (wantedMac.equals(normalizeMac(printer.getPrinterMacAddress()))) {
                return printer;
            }
        }
        return null;
    }

    public static boolean isSavedPrinterAllowed(Context context, String mac) {
        return findPrinterByMac(context, mac) != null;
    }

    /**
     * Explicitly clears the backend printer cache.
     * This is not called by clearSessionData(), because printers must remain
     * available when the device is offline or the user logs in again offline.
     */
    public static void clearSavedPrinters(Context context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_PRINTERS_JSON)
                .remove(KEY_PRINTERS_SAVED_AT)
                .remove(KEY_PRINTER_LANGUAGE_MAP)
                .apply();
    }

    // ---------------- Login preferences ----------------

    public static void saveCredentials(Context ctx, String user, String pass, boolean remember) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor e = prefs.edit();
        e.putBoolean(KEY_REMEMBER, remember);
        if (remember) {
            e.putString(KEY_SAVED_USER, user);
            e.putString(KEY_SAVED_PASS, pass);
        } else {
            e.remove(KEY_SAVED_USER);
            e.remove(KEY_SAVED_PASS);
            e.remove(KEY_REMEMBER);
        }
        e.apply();
    }

    public static boolean isRemembered(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_REMEMBER, false);
    }

    public static String getSavedUser(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SAVED_USER, "");
    }

    public static String getSavedPass(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SAVED_PASS, "");
    }

    public static void clearSessionData(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor e = prefs.edit();
        e.remove("auth_token");
        e.remove("user_id");
        e.remove("user_profile_json");
        e.remove("last_sync_time");
        // Do not remove the printer cache: it is required for offline operation.
        e.apply();
    }

    public static String dumpAllPrefs(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Map<String, ?> all = prefs.getAll();
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            sb.append(entry.getKey())
                    .append(" => ")
                    .append(String.valueOf(entry.getValue()))
                    .append("\n");
        }
        return sb.toString();
    }

    public static void savePermissions(Context ctx, Map<String, List<String>> permissions) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = GSON.toJson(permissions == null ? new HashMap<>() : permissions);
        prefs.edit().putString(KEY_PERMISSIONS_JSON, json).apply();
    }

    public static Map<String, List<String>> getPermissions(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_PERMISSIONS_JSON, null);
        if (json == null) return new HashMap<>();
        Type type = new TypeToken<Map<String, List<String>>>() {}.getType();
        return GSON.fromJson(json, type);
    }

    public static boolean hasPermission(Context ctx, String permission) {
        Map<String, List<String>> perms = getPermissions(ctx);
        if (perms == null || perms.isEmpty()) return false;
        for (List<String> list : perms.values()) {
            if (list != null && list.contains(permission)) return true;
        }
        return false;
    }

    // ---------------- Allowed stages cache ----------------

    public static void saveAllowedStages(Context ctx, List<String> stages) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_ALLOWED_STAGES, GSON.toJson(stages)).apply();
    }

    public static List<String> getAllowedStages(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_ALLOWED_STAGES, "[]");
        return GSON.fromJson(json, new TypeToken<List<String>>() {}.getType());
    }

    // ---------------- RFID power preferences ----------------

    public static void saveRfidPower(Context context, int power) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putInt(KEY_RFID_POWER, power).apply();
    }

    public static int getRfidPower(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getInt(KEY_RFID_POWER, 30);
    }

    public static void clearRfidPower(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().remove(KEY_RFID_POWER).apply();
    }

    // ---------------- Helper to read current RFID power ----------------

    public static class PowerResult {
        public final Integer power;
        public final String method;

        public PowerResult(Integer power, String method) {
            this.power = power;
            this.method = method;
        }
    }

    public static PowerResult readCurrentRfidPower(UHFService device) {
        if (device == null) {
            Log.w(TAG, "readCurrentRfidPower: device is null");
            return null;
        }

        String[] getterCandidates = new String[]{
                "getPower", "getOutputPower", "getRfPower", "getTxPower", "getPowerDbm"
        };

        Integer currentPower = null;
        String usedMethod = null;

        for (String name : getterCandidates) {
            try {
                Method m = device.getClass().getMethod(name);
                m.setAccessible(true);
                Object result = m.invoke(device);
                if (result instanceof Integer) {
                    currentPower = (Integer) result;
                    usedMethod = name;
                    break;
                } else if (result != null) {
                    currentPower = Integer.parseInt(String.valueOf(result));
                    usedMethod = name;
                    break;
                }
            } catch (Exception ignored) {
            }
        }

        if (currentPower != null) return new PowerResult(currentPower, usedMethod);

        try {
            Method getParams = device.getClass().getMethod("getParameters", int.class);
            for (int paramId = 0; paramId <= 40; paramId++) {
                try {
                    Object res = getParams.invoke(device, paramId);
                    if (res != null) {
                        int v = Integer.parseInt(String.valueOf(res));
                        if (v >= 0 && v <= 40) {
                            return new PowerResult(v, "getParameters(" + paramId + ")");
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }

        return null;
    }

    // ---------------- License verification ----------------

    public static void setLicenseVerified(Context ctx, boolean verified) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_LICENSE_VERIFIED, verified)
                .apply();
    }

    public static boolean isLicenseVerified(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_LICENSE_VERIFIED, false);
    }

    public static void saveLicenseInfo(Context ctx, String key, String endDate) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LICENSE_KEY, key)
                .putString(KEY_LICENSE_END_DATE, endDate)
                .apply();
    }

    // ---------------- User info (name + working stages) ----------------

    public static void saveHeaderUser(Context ctx, String userName, String workingStage) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString(KEY_USER_NAME, userName == null ? "" : userName)
                .putString(KEY_WORKING_STAGE, workingStage == null ? "" : workingStage)
                .apply();
    }

    public static String getHeaderUserName(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_USER_NAME, "User");
    }

    public static String getHeaderWorkingStage(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_WORKING_STAGE, "-");
    }

    // ---------------- Printer language storage ----------------

    /**
     * Save printer language globally (default for printers without a mapping).
     * Example values: "ZPL", "TSPL", "ESC_POS", "AUTO".
     */
    public static void savePrinterLanguageGlobal(Context ctx, String lang) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString(KEY_PRINTER_LANGUAGE_GLOBAL, normalizeLanguage(lang))
                .apply();
    }

    public static String getPrinterLanguageGlobal(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return normalizeLanguage(prefs.getString(KEY_PRINTER_LANGUAGE_GLOBAL, "AUTO"));
    }

    /**
     * Saves a language override for one MAC address.
     */
    public static void savePrinterLanguageForMac(Context ctx, String mac, String lang) {
        String normalizedMac = normalizeMac(mac);
        if (!isValidNormalizedMac(normalizedMac)) return;

        String canonicalMac = canonicalizeMac(mac);
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_PRINTER_LANGUAGE_MAP, "{}");

        try {
            JSONObject obj = new JSONObject(json);
            obj.put(canonicalMac, normalizeLanguage(lang));
            prefs.edit().putString(KEY_PRINTER_LANGUAGE_MAP, obj.toString()).apply();
        } catch (Exception e) {
            Log.w(TAG, "savePrinterLanguageForMac failed: " + e.getMessage(), e);
            try {
                JSONObject fallback = new JSONObject();
                fallback.put(canonicalMac, normalizeLanguage(lang));
                prefs.edit().putString(KEY_PRINTER_LANGUAGE_MAP, fallback.toString()).apply();
            } catch (Exception ex) {
                Log.w(TAG, "Printer language fallback save failed: " + ex.getMessage(), ex);
            }
        }
    }

    /**
     * Language priority:
     * 1. language in the cached backend printer object;
     * 2. saved per-MAC language map;
     * 3. global language;
     * 4. AUTO.
     */
    public static String getPrinterLanguageForMac(Context ctx, String mac) {
        if (mac == null || mac.trim().isEmpty()) return "AUTO";

        LoginResponse.LoginData.Printer apiPrinter = findPrinterByMac(ctx, mac);
        if (apiPrinter != null
                && apiPrinter.getPrinterLanguage() != null
                && !apiPrinter.getPrinterLanguage().trim().isEmpty()) {
            return normalizeLanguage(apiPrinter.getPrinterLanguage());
        }

        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_PRINTER_LANGUAGE_MAP, "{}");
        String wantedMac = normalizeMac(mac);

        try {
            JSONObject obj = new JSONObject(json);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String storedMac = keys.next();
                if (wantedMac.equals(normalizeMac(storedMac))) {
                    String language = obj.optString(storedMac, "AUTO");
                    return normalizeLanguage(language);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "getPrinterLanguageForMac parse failed: " + e.getMessage());
        }

        return getPrinterLanguageGlobal(ctx);
    }

    // ---------------- Internal printer helpers ----------------

    private static List<LoginResponse.LoginData.Printer> sanitizePrinters(
            List<LoginResponse.LoginData.Printer> printers
    ) {
        LinkedHashMap<String, LoginResponse.LoginData.Printer> uniquePrinters =
                new LinkedHashMap<>();

        if (printers == null) return new ArrayList<>();

        for (LoginResponse.LoginData.Printer printer : printers) {
            if (printer == null) continue;

            String normalizedMac = normalizeMac(printer.getPrinterMacAddress());
            if (!isValidNormalizedMac(normalizedMac)) {
                Log.w(TAG, "Ignoring printer with invalid MAC address");
                continue;
            }

            // If the API accidentally contains a duplicate, keep the first item.
            if (!uniquePrinters.containsKey(normalizedMac)) {
                uniquePrinters.put(normalizedMac, printer);
            }
        }

        return new ArrayList<>(uniquePrinters.values());
    }

    private static String normalizeMac(String mac) {
        if (mac == null) return "";
        return mac.trim()
                .replace(":", "")
                .replace("-", "")
                .replaceAll("\\s+", "")
                .toUpperCase(Locale.US);
    }

    private static boolean isValidNormalizedMac(String normalizedMac) {
        return normalizedMac != null && normalizedMac.matches("[0-9A-F]{12}");
    }

    private static String canonicalizeMac(String mac) {
        String normalizedMac = normalizeMac(mac);
        if (!isValidNormalizedMac(normalizedMac)) {
            return mac == null ? "" : mac.trim().toUpperCase(Locale.US);
        }

        StringBuilder formatted = new StringBuilder(17);
        for (int i = 0; i < normalizedMac.length(); i += 2) {
            if (formatted.length() > 0) formatted.append(':');
            formatted.append(normalizedMac, i, i + 2);
        }
        return formatted.toString();
    }

    private static String normalizeLanguage(String language) {
        if (language == null || language.trim().isEmpty()) return "AUTO";
        return language.trim().toUpperCase(Locale.US);
    }
}