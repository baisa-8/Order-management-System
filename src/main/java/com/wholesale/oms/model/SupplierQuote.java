package com.wholesale.oms.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Simulated quote returned by an external wholesale supplier for a product SKU.
 */
public record SupplierQuote(
        String supplierName,
        String sku,
        BigDecimal quotedPrice,
        Instant quotedAt
) {
}
