package com.wholesale.oms.model;

import java.time.Instant;
import java.util.List;

/**
 * Outcome summary for a CSV stock receipt import, including applied count and rejected rows.
 */
public record StockImportReport(
        Long receiptId,
        String sourceFile,
        int totalDataLines,
        int appliedCount,
        int totalUnitsAdded,
        List<StockImportRejection> rejections,
        Instant importedAt
) {
    public StockImportReport {
        rejections = rejections == null ? List.of() : List.copyOf(rejections);
    }
}
