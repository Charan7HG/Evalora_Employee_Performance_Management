package com.evalora.backend.util;

import java.nio.charset.StandardCharsets;

/**
 * The one password policy used across registration, activation, change-password,
 * reset-password, and bootstrap seeders.
 *
 * <p>Rules: at least 8 characters, at most 72 UTF-8 bytes (BCrypt limit), at
 * least one letter, at least one number and at least one special
 * (non-alphanumeric, non-whitespace) character.</p>
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_UTF8_BYTES = 72;

    public static final String MESSAGE =
            "Password must be at least 8 characters long and contain a letter, a number and a special character.";

    public static final String MAX_LENGTH_MESSAGE =
            "Password must be at most 72 UTF-8 bytes long.";

    private static final String REGEX =
            "^(?=.*[A-Za-z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s]).{" + MIN_LENGTH + ",}$";

    private PasswordPolicy() {
    }

    public static boolean exceedsMaxBytes(String password) {
        return password != null
                && password.getBytes(StandardCharsets.UTF_8).length > MAX_UTF8_BYTES;
    }

    public static String violationMessage(String password) {
        if (password == null) {
            return MESSAGE;
        }
        if (exceedsMaxBytes(password)) {
            return MAX_LENGTH_MESSAGE;
        }
        if (!password.matches(REGEX)) {
            return MESSAGE;
        }
        return null;
    }

    public static boolean isValid(String password) {
        return violationMessage(password) == null;
    }
}
