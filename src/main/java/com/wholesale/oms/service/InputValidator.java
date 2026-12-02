package com.wholesale.oms.service;

import com.wholesale.oms.exception.ValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Validates and normalizes all user and CSV input before it reaches persistence.
 */
public final class InputValidator {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}$");
    private static final Pattern SKU_PATTERN =
            Pattern.compile("^[A-Z0-9][A-Z0-9_-]{1,63}$");
    private static final Pattern PHONE_PATTERN =
            Pattern.compile("^[0-9+()\\-\\s]{6,30}$");

    private InputValidator() {
    }

    public static String normalizeName(String raw, String fieldName, int maxLength) {
        if (raw == null) {
            throw new ValidationException(fieldName + " is required");
        }
        String trimmed = raw.trim().replaceAll("\\s+", " ");
        if (trimmed.isEmpty() || trimmed.length() > maxLength) {
            throw new ValidationException(fieldName + " must be between 1 and " + maxLength + " characters");
        }
        return trimmed;
    }

    public static String normalizeEmail(String raw) {
        if (raw == null) {
            throw new ValidationException("Email is required");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || normalized.length() > 190 || !EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new ValidationException("Invalid email format");
        }
        return normalized;
    }

    public static String normalizePhone(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (!PHONE_PATTERN.matcher(trimmed).matches()) {
            throw new ValidationException("Phone must be 6-30 characters containing digits, spaces, +, -, or parentheses");
        }
        return trimmed;
    }

    public static String normalizeSku(String raw) {
        if (raw == null) {
            throw new ValidationException("SKU is required");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!SKU_PATTERN.matcher(normalized).matches()) {
            throw new ValidationException("SKU must be 2-64 alphanumeric characters (may include '-' or '_')");
        }
        return normalized;
    }

    public static BigDecimal validateMoney(BigDecimal amount, String fieldName, boolean allowZero) {
        if (amount == null) {
            throw new ValidationException(fieldName + " is required");
        }
        int cmp = amount.compareTo(BigDecimal.ZERO);
        if (allowZero ? cmp < 0 : cmp <= 0) {
            throw new ValidationException(fieldName + (allowZero ? " must be non-negative" : " must be positive"));
        }
        BigDecimal normalized = amount.stripTrailingZeros();
        if (normalized.scale() > 2) {
            throw new ValidationException(fieldName + " can have at most 2 decimal places");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    public static int validatePositiveInt(int value, String fieldName) {
        if (value <= 0) {
            throw new ValidationException(fieldName + " must be greater than zero");
        }
        return value;
    }

    public static int validateNonNegativeInt(int value, String fieldName) {
        if (value < 0) {
            throw new ValidationException(fieldName + " must be zero or greater");
        }
        return value;
    }

    public static String normalizeActor(String actor) {
        if (actor == null || actor.isBlank()) {
            return "staff-operator";
        }
        String trimmed = actor.trim();
        return trimmed.length() > 80 ? trimmed.substring(0, 80) : trimmed;
    }

    public static String normalizeOptionalText(String raw, int maxLength) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() > maxLength) {
            throw new ValidationException("Text exceeds maximum length of " + maxLength + " characters");
        }
        return trimmed;
    }
}
