package com.wholesale.oms.model;

/**
 * Single applied line of an imported stock receipt.
 */
public record StockReceiptLine(
        Long id,
        Long receiptId,
        long productId,
        String sku,
        int quantity,
        String reference
) {
}
