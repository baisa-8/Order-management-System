package com.wholesale.oms.model;

/**
 * Rejected CSV line recorded during stock receipt import.
 */
public record StockImportRejection(
        int lineNumber,
        String rawLine,
        String reason
) {
}
