package com.wholesale.oms.integration;

import com.wholesale.oms.model.Product;
import com.wholesale.oms.report.ReportService;
import com.wholesale.oms.report.ReportService.CategorySalesShare;
import com.wholesale.oms.report.ReportService.CustomerSpend;
import com.wholesale.oms.report.ReportService.InventoryValuationReport;
import com.wholesale.oms.report.ReportService.MonthlyRevenue;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SeedDataReportIT extends MySqlIntegrationTestBase {

    @Test
    void reports_matchHandCalculatedSeedDataValues() throws Exception {
        loadSeedSql();
        ReportService reportService = new ReportService(orderDao, productDao);

        List<MonthlyRevenue> monthly = reportService.revenueByMonth();
        assertThat(monthly).containsExactly(
                new MonthlyRevenue(YearMonth.of(2026, 9), 2L, new BigDecimal("980.00")),
                new MonthlyRevenue(YearMonth.of(2026, 10), 2L, new BigDecimal("790.00")),
                new MonthlyRevenue(YearMonth.of(2026, 11), 1L, new BigDecimal("260.00"))
        );

        List<CustomerSpend> topCustomers = reportService.topCustomers(10);
        assertThat(topCustomers).hasSize(3);
        assertThat(topCustomers.get(0).customerName()).isEqualTo("BrightMart Wholesale");
        assertThat(topCustomers.get(0).totalSpend()).isEqualByComparingTo("820.00");
        assertThat(topCustomers.get(1).customerName()).isEqualTo("Acme Retail Ltd");
        assertThat(topCustomers.get(1).totalSpend()).isEqualByComparingTo("760.00");
        assertThat(topCustomers.get(2).customerName()).isEqualTo("Crestwood Grocers");
        assertThat(topCustomers.get(2).totalSpend()).isEqualByComparingTo("450.00");

        List<CategorySalesShare> categories = reportService.categorySalesShare();
        assertThat(categories).containsExactly(
                new CategorySalesShare("Beverages", 40, new BigDecimal("730.00"), new BigDecimal("35.96")),
                new CategorySalesShare("Pantry", 18, new BigDecimal("720.00"), new BigDecimal("35.47")),
                new CategorySalesShare("Packaging", 19, new BigDecimal("580.00"), new BigDecimal("28.57"))
        );

        InventoryValuationReport valuation = reportService.inventoryValuation();
        assertThat(valuation.totalUnits()).isEqualTo(230);
        assertThat(valuation.totalValuation()).isEqualByComparingTo("5982.00");
        assertThat(valuation.lowStockCount()).isEqualTo(3L);

        assertThat(productDao.findLowStock())
                .extracting(Product::sku)
                .containsExactly("SKU-PKG-002", "SKU-PAN-002", "SKU-BEV-002");
    }
}
