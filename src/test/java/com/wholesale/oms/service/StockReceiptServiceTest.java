package com.wholesale.oms.service;

import com.wholesale.oms.fakes.InMemoryTestStore;
import com.wholesale.oms.io.StockCsvParser;
import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.StockImportReport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class StockReceiptServiceTest {

    @TempDir
    Path tempDir;

    private InMemoryTestStore store;
    private ProductService productService;
    private StockReceiptService stockReceiptService;

    @BeforeEach
    void setUp() {
        store = new InMemoryTestStore();
        Clock clock = Clock.fixed(Instant.parse("2026-11-01T10:00:00Z"), ZoneOffset.UTC);
        AuditService auditService = new AuditService(store.auditLogDao, clock);
        productService = new ProductService(store.productDao, auditService, store, clock);
        stockReceiptService = new StockReceiptService(
                store.productDao, store.stockReceiptDao, auditService, store, new StockCsvParser(), clock);
    }

    @Test
    void importFromCsv_appliesValidLinesAndReportsMalformedAndUnknownSkus() throws IOException {
        Product coffee = productService.createProduct("SKU-BEV-001", "Coffee", "Beverages",
                new BigDecimal("24.00"), 10, 5, "staff");
        Product tea = productService.createProduct("SKU-BEV-002", "Tea", "Beverages",
                new BigDecimal("16.00"), 5, 10, "staff");

        Path csv = tempDir.resolve("receipt.csv");
        Files.writeString(csv, """
                sku,quantity,reference
                sku-bev-001,15,PO-101
                SKU-BEV-002,20,PO-102
                SKU-UNKNOWN,12,PO-103
                SKU-BEV-001,-4,PO-104
                bad-columns-only
                """);

        StockImportReport report = stockReceiptService.importFromCsv(csv, "receiver");

        assertThat(report.totalDataLines()).isEqualTo(5);
        assertThat(report.appliedCount()).isEqualTo(2);
        assertThat(report.totalUnitsAdded()).isEqualTo(35);
        assertThat(report.rejections()).hasSize(3);
        assertThat(productService.getById(coffee.id()).stockQty()).isEqualTo(25);
        assertThat(productService.getById(tea.id()).stockQty()).isEqualTo(25);
        assertThat(stockReceiptService.listRecentReceipts(5)).hasSize(1);
        assertThat(store.allAuditLogs())
                .anyMatch(a -> a.action().equals("STOCK_RECEIPT_IMPORTED"));
    }
}
