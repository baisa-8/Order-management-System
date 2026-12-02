package com.wholesale.oms.model;

import com.wholesale.oms.exception.ValidationException;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Cash payment details including receipt number and tendered amount.
 */
public record CashPayment(String receiptNumber, BigDecimal tenderedAmount) implements PaymentMethod {

    public CashPayment {
        receiptNumber = receiptNumber == null ? "" : receiptNumber.trim();
        if (receiptNumber.isEmpty() || receiptNumber.length() > 100) {
            throw new ValidationException("Cash receipt number must be between 1 and 100 characters");
        }
        Objects.requireNonNull(tenderedAmount, "Tendered amount is required");
        if (tenderedAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ValidationException("Tendered cash amount must be positive");
        }
    }

    @Override
    public String type() {
        return "CASH";
    }

    @Override
    public String referenceCode() {
        return receiptNumber;
    }

    @Override
    public String summary() {
        return "Cash tendered=" + tenderedAmount.toPlainString() + ", receipt=" + receiptNumber;
    }
}
