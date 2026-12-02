package com.wholesale.oms.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Wholesale order aggregate containing status, total, timestamps, and immutable line items.
 */
public record Order(
        Long id,
        long customerId,
        String customerName,
        OrderStatus status,
        BigDecimal totalAmount,
        Instant createdAt,
        Instant updatedAt,
        List<OrderLine> lines
) {
    public Order {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
