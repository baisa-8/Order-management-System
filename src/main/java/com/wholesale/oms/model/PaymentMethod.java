package com.wholesale.oms.model;

/**
 * Sealed payment instrument hierarchy supporting Cash, Card, and UPI payments.
 */
public sealed interface PaymentMethod permits CashPayment, CardPayment, UpiPayment {

    String type();

    String referenceCode();

    String summary();
}
