package com.wholesale.oms.model;

import java.math.BigDecimal;

/**
 * Individual line item within a wholesale order.
 */
public record OrderLine(
        Long id,
        Long orderId,
        long productId,
        String sku,
        String productName,
        String category,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
