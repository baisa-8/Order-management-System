package com.wholesale.oms.model;

import com.wholesale.oms.exception.ValidationException;

import java.util.Locale;

/**
 * Card payment details capturing card network brand, masked last 4 digits, and authorization code.
 */
public record CardPayment(String cardBrand, String last4Digits, String authCode) implements PaymentMethod {

    public CardPayment {
        cardBrand = cardBrand == null ? "" : cardBrand.trim().toUpperCase(Locale.ROOT);
        last4Digits = last4Digits == null ? "" : last4Digits.trim();
        authCode = authCode == null ? "" : authCode.trim().toUpperCase(Locale.ROOT);

        if (cardBrand.isEmpty() || cardBrand.length() > 30) {
            throw new ValidationException("Card brand must be between 1 and 30 characters");
        }
        if (!last4Digits.matches("\\d{4}")) {
            throw new ValidationException("Card last 4 digits must be exactly 4 numeric digits");
        }
        if (authCode.isEmpty() || authCode.length() > 80) {
            throw new ValidationException("Card authorization code must be between 1 and 80 characters");
        }
    }

    @Override
    public String type() {
        return "CARD";
    }

    @Override
    public String referenceCode() {
        return authCode;
    }

    @Override
    public String summary() {
        return cardBrand + " ****" + last4Digits;
    }
}
