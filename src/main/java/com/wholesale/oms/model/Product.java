package com.wholesale.oms.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Wholesale catalog product with optimistic locking version.
 */
public record Product(
        Long id,
        String sku,
        String name,
        String category,
        BigDecimal price,
        int stockQty,
        int reorderLevel,
        long version,
        Instant createdAt,
        Instant updatedAt
) {
    public boolean isLowStock() {
        return stockQty <= reorderLevel;
    }
}
