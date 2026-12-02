package com.wholesale.oms.model;

/**
 * Validated row parsed from an incoming stock receipt CSV.
 */
public record StockCsvRow(
        int lineNumber,
        String sku,
        int quantity,
        String reference
) {
}
