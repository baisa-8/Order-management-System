package com.wholesale.oms.report;

import com.wholesale.oms.fakes.InMemoryTestStore;
import com.wholesale.oms.io.ReportCsvExporter;
import com.wholesale.oms.model.Customer;
import com.wholesale.oms.model.OrderLine;
import com.wholesale.oms.model.OrderStatus;
import com.wholesale.oms.model.StockImportRejection;
import com.wholesale.oms.report.ReportService.CategorySalesShare;
import com.wholesale.oms.report.ReportService.CustomerSpend;
import com.wholesale.oms.report.ReportService.InventoryValuationReport;
import com.wholesale.oms.report.ReportService.MonthlyRevenue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReportServiceAndExporterTest {

    @TempDir
    Path tempDir;

    private InMemoryTestStore store;
    private ReportService reportService;
    private ReportCsvExporter exporter;

    @BeforeEach
    void setUp() {
        store = new InMemoryTestStore();
        reportService = new ReportService(store.orderDao, store.productDao);
        exporter = new ReportCsvExporter();

        Instant t0 = Instant.parse("2026-08-01T08:00:00Z");
        Customer c1 = store.customerDao.insert("Acme Retail Ltd", "acme@example.com", null, t0);
        Customer c2 = store.customerDao.insert("BrightMart Wholesale", "bright@example.com", null, t0);

        var p1 = store.productDao.insert("SKU-BEV-001", "Coffee", "Beverages", new BigDecimal("24.00"), 50, 15, t0);
        var p2 = store.productDao.insert("SKU-BEV-002", "Tea", "Beverages", new BigDecimal("16.00"), 12, 20, t0);
        var p3 = store.productDao.insert("SKU-PAN-001", "Olive Oil", "Pantry", new BigDecimal("45.00"), 30, 10, t0);

        store.orderDao.insertOrder(c1.id(), OrderStatus.SHIPPED, new BigDecimal("420.00"), List.of(
                new OrderLine(null, null, p1.id(), p1.sku(), p1.name(), p1.category(), 10, new BigDecimal("24.00"), new BigDecimal("240.00")),
                new OrderLine(null, null, p3.id(), p3.sku(), p3.name(), p3.category(), 4, new BigDecimal("45.00"), new BigDecimal("180.00"))
        ), Instant.parse("2026-09-10T10:00:00Z"));

        store.orderDao.insertOrder(c2.id(), OrderStatus.PAID, new BigDecimal("160.00"), List.of(
                new OrderLine(null, null, p2.id(), p2.sku(), p2.name(), p2.category(), 10, new BigDecimal("16.00"), new BigDecimal("160.00"))
        ), Instant.parse("2026-10-05T10:00:00Z"));

        // NEW and CANCELLED orders must be excluded from revenue/spend/category share
        store.orderDao.insertOrder(c2.id(), OrderStatus.NEW, new BigDecimal("999.00"), List.of(
                new OrderLine(null, null, p1.id(), p1.sku(), p1.name(), p1.category(), 10, new BigDecimal("24.00"), new BigDecimal("240.00"))
        ), Instant.parse("2026-10-06T10:00:00Z"));
        store.orderDao.insertOrder(c1.id(), OrderStatus.CANCELLED, new BigDecimal("999.00"), List.of(
                new OrderLine(null, null, p1.id(), p1.sku(), p1.name(), p1.category(), 10, new BigDecimal("24.00"), new BigDecimal("240.00"))
        ), Instant.parse("2026-10-07T10:00:00Z"));
    }

    @Test
    void reports_computeExactAggregationsAndExportAtomically() throws IOException {
        List<MonthlyRevenue> monthly = reportService.revenueByMonth();
        assertThat(monthly).containsExactly(
                new MonthlyRevenue(YearMonth.of(2026, 9), 1L, new BigDecimal("420.00")),
                new MonthlyRevenue(YearMonth.of(2026, 10), 1L, new BigDecimal("160.00"))
        );

        List<CustomerSpend> top = reportService.topCustomers(10);
        assertThat(top).extracting(CustomerSpend::customerName, CustomerSpend::totalSpend)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Acme Retail Ltd", new BigDecimal("420.00")),
                        org.assertj.core.groups.Tuple.tuple("BrightMart Wholesale", new BigDecimal("160.00"))
                );

        List<CategorySalesShare> categories = reportService.categorySalesShare();
        assertThat(categories).hasSize(2);
        assertThat(categories.get(0).category()).isEqualTo("Beverages");
        assertThat(categories.get(0).revenue()).isEqualByComparingTo("400.00");
        assertThat(categories.get(0).sharePercent()).isEqualByComparingTo("68.97");
        assertThat(categories.get(1).category()).isEqualTo("Pantry");
        assertThat(categories.get(1).revenue()).isEqualByComparingTo("180.00");
        assertThat(categories.get(1).sharePercent()).isEqualByComparingTo("31.03");

        InventoryValuationReport valuation = reportService.inventoryValuation();
        assertThat(valuation.totalUnits()).isEqualTo(92);
        assertThat(valuation.totalValuation()).isEqualByComparingTo("2742.00");
        assertThat(valuation.lowStockCount()).isEqualTo(1L);

        Path revCsv = exporter.exportMonthlyRevenue(tempDir.resolve("out/rev.csv"), monthly);
        Path custCsv = exporter.exportTopCustomers(tempDir.resolve("out/cust.csv"), top);
        Path catCsv = exporter.exportCategoryShare(tempDir.resolve("out/cat.csv"), categories);
        Path invCsv = exporter.exportInventoryValuation(tempDir.resolve("out/inv.csv"), valuation);
        Path rejCsv = exporter.exportStockRejections(tempDir.resolve("out/rej.csv"),
                List.of(new StockImportRejection(2, "BAD,1,R", "Invalid SKU")));

        assertThat(Files.readString(revCsv)).contains("2026-09,1,420.00");
        assertThat(Files.readString(custCsv)).contains("Acme Retail Ltd,1,420.00");
        assertThat(Files.readString(catCsv)).contains("Beverages,20,400.00,68.97");
        assertThat(Files.readString(invCsv)).contains("SKU-BEV-002,Tea,Beverages,12,20,16.00,192.00,true");
        assertThat(Files.readString(rejCsv)).contains("2,\"BAD,1,R\",Invalid SKU");
    }
}
