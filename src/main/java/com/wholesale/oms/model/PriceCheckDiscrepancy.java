package com.wholesale.oms.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Price check result for a product whose current catalog price differs from the best supplier quote by > 10%.
 */
public record PriceCheckDiscrepancy(
        Product product,
        BigDecimal bestQuote,
        String bestSupplier,
        BigDecimal percentDiff,
        List<SupplierQuote> quotes
) {
    public PriceCheckDiscrepancy {
        quotes = quotes == null ? List.of() : List.copyOf(quotes);
    }
}
