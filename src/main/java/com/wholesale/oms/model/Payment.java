package com.wholesale.oms.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Recorded payment against an order.
 */
public record Payment(
        Long id,
        long orderId,
        PaymentMethod method,
        BigDecimal amount,
        Instant paidAt
) {
}
