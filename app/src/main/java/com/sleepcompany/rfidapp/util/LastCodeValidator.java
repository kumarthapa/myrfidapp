package com.sleepcompany.rfidapp.util;

import java.util.Locale;
import java.util.regex.Pattern;

public final class LastCodeValidator {

    private LastCodeValidator() {}

    // First character can now be 0-9
    private static final Pattern PATTERN =
            Pattern.compile("^[0-9][A-Z0-9]{1,4}$");

    /** Normalize input: trim + uppercase */
    public static String normalize(String input) {
        return input == null
                ? ""
                : input.trim().toUpperCase(Locale.ROOT);
    }

    /** True if valid last code */
    public static boolean isValid(String input) {
        String v = normalize(input);

        if (v.length() < 2 || v.length() > 5) {
            return false;
        }

        return PATTERN.matcher(v).matches();
    }

    /** Error message (null if valid) */
    public static String getError(String input) {
        String v = normalize(input);

        if (v.isEmpty()) {
            return "Enter 2 to 5 characters. First must be digit 0-9.";
        }

        if (v.length() < 2) {
            return "Minimum 2 characters required.";
        }

        if (v.length() > 5) {
            return "Maximum 5 characters allowed.";
        }

        if (!PATTERN.matcher(v).matches()) {
            return "Invalid format. First char must be digit 0-9. Only letters and digits allowed.";
        }

        return null;
    }
}