package com.wholesale.oms.model;

import java.time.Instant;
import java.util.List;

/**
 * Persisted stock receipt header and applied lines.
 */
public record StockReceipt(
        Long id,
        String sourceFile,
        int appliedLines,
        int rejectedLines,
        String receivedBy,
        Instant receivedAt,
        List<StockReceiptLine> lines
) {
    public StockReceipt {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
