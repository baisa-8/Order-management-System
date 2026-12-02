package com.wholesale.oms.dao;

import com.wholesale.oms.model.StockReceipt;
import com.wholesale.oms.model.StockReceiptLine;

import java.time.Instant;
import java.util.List;

public interface StockReceiptDao {

    StockReceipt insert(
            String sourceFile,
            int appliedLines,
            int rejectedLines,
            String receivedBy,
            Instant receivedAt,
            List<StockReceiptLine> lines
    );

    List<StockReceipt> findRecent(int limit);
}
