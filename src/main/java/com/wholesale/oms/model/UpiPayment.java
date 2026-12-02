package com.wholesale.oms.model;

import com.wholesale.oms.exception.ValidationException;

import java.util.Locale;

/**
 * UPI payment details capturing payer VPA/UPI ID and transaction reference.
 */
public record UpiPayment(String upiId, String transactionRef) implements PaymentMethod {

    public UpiPayment {
        upiId = upiId == null ? "" : upiId.trim().toLowerCase(Locale.ROOT);
        transactionRef = transactionRef == null ? "" : transactionRef.trim();

        if (!upiId.matches("^[a-z0-9._-]{2,64}@[a-z0-9.-]{2,64}$")) {
            throw new ValidationException("UPI ID must follow the format handle@provider");
        }
        if (transactionRef.isEmpty() || transactionRef.length() > 100) {
            throw new ValidationException("UPI transaction reference must be between 1 and 100 characters");
        }
    }

    @Override
    public String type() {
        return "UPI";
    }

    @Override
    public String referenceCode() {
        return transactionRef;
    }

    @Override
    public String summary() {
        return upiId;
    }
}
