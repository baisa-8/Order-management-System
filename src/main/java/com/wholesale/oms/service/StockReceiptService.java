package com.wholesale.oms.service;

import com.wholesale.oms.dao.ProductDao;
import com.wholesale.oms.dao.StockReceiptDao;
import com.wholesale.oms.dao.TransactionManager;
import com.wholesale.oms.io.StockCsvParser;
import com.wholesale.oms.io.StockCsvParser.ParsedStockCsv;
import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.StockCsvRow;
import com.wholesale.oms.model.StockImportRejection;
import com.wholesale.oms.model.StockImportReport;
import com.wholesale.oms.model.StockReceipt;
import com.wholesale.oms.model.StockReceiptLine;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Imports incoming stock CSV files, rejecting malformed or unknown-SKU rows and applying all valid lines atomically.
 */
public class StockReceiptService {

    private final ProductDao productDao;
    private final StockReceiptDao stockReceiptDao;
    private final AuditService auditService;
    private final TransactionManager txManager;
    private final StockCsvParser csvParser;
    private final Clock clock;

    public StockReceiptService(
            ProductDao productDao,
            StockReceiptDao stockReceiptDao,
            AuditService auditService,
            TransactionManager txManager,
            StockCsvParser csvParser,
            Clock clock
    ) {
        this.productDao = productDao;
        this.stockReceiptDao = stockReceiptDao;
        this.auditService = auditService;
        this.txManager = txManager;
        this.csvParser = csvParser;
        this.clock = clock;
    }

    public StockImportReport importFromCsv(Path csvPath, String actor) {
        ParsedStockCsv parsed = csvParser.parse(csvPath);
        String sourceName = csvPath.getFileName().toString();
        String safeActor = InputValidator.normalizeActor(actor);

        return txManager.inTransaction(() -> {
            Instant now = clock.instant();
            List<StockImportRejection> rejections = new ArrayList<>(parsed.rejections());
            List<StockReceiptLine> appliedLines = new ArrayList<>();
            int totalUnitsAdded = 0;

            for (StockCsvRow row : parsed.validRows()) {
                Optional<Product> maybeProduct = productDao.findBySku(row.sku());
                if (maybeProduct.isEmpty()) {
                    rejections.add(new StockImportRejection(
                            row.lineNumber(),
                            row.sku() + "," + row.quantity() + "," + row.reference(),
                            "Unknown product SKU: " + row.sku()
                    ));
                    continue;
                }
                Product product = maybeProduct.get();
                productDao.incrementStock(product.id(), row.quantity(), now);
                totalUnitsAdded += row.quantity();
                appliedLines.add(new StockReceiptLine(
                        null,
                        null,
                        product.id(),
                        product.sku(),
                        row.quantity(),
                        row.reference()
                ));
            }

            StockReceipt saved = stockReceiptDao.insert(
                    sourceName,
                    appliedLines.size(),
                    rejections.size(),
                    safeActor,
                    now,
                    appliedLines
            );

            auditService.record(safeActor, "STOCK_RECEIPT_IMPORTED", "STOCK_RECEIPT", String.valueOf(saved.id()),
                    "Imported " + sourceName + ": applied=" + appliedLines.size()
                            + ", rejected=" + rejections.size() + ", units=" + totalUnitsAdded);

            return new StockImportReport(
                    saved.id(),
                    sourceName,
                    parsed.totalDataLines(),
                    appliedLines.size(),
                    totalUnitsAdded,
                    rejections,
                    now
            );
        });
    }

    public List<StockReceipt> listRecentReceipts(int limit) {
        return stockReceiptDao.findRecent(Math.max(1, Math.min(limit, 100)));
    }
}
