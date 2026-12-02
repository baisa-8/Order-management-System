package com.wholesale.oms.app;

import com.wholesale.oms.config.AppConfig;
import com.wholesale.oms.fakes.InMemoryTestStore;
import com.wholesale.oms.io.ReportCsvExporter;
import com.wholesale.oms.io.StockCsvParser;
import com.wholesale.oms.report.ReportService;
import com.wholesale.oms.service.AuditService;
import com.wholesale.oms.service.CustomerService;
import com.wholesale.oms.service.OrderService;
import com.wholesale.oms.service.PaymentService;
import com.wholesale.oms.service.PriceCheckService;
import com.wholesale.oms.service.ProductService;
import com.wholesale.oms.service.SimulatedSupplierQuoteClient;
import com.wholesale.oms.service.StockReceiptService;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AppConfigAndConsoleTest {

    @Test
    void appConfig_loadsFromEnvAndRedactsPassword() {
        Map<String, String> env = Map.of(
                "OMS_DB_URL", "jdbc:mysql://db.internal:3306/oms",
                "OMS_DB_USER", "oms_app",
                "OMS_DB_PASSWORD", "super-secret-password",
                "OMS_DB_POOL_SIZE", "12",
                "OMS_ACTOR", "manager1"
        );
        AppConfig cfg = AppConfig.load(null, env::get);

        assertThat(cfg.dbUser()).isEqualTo("oms_app");
        assertThat(cfg.maxPoolSize()).isEqualTo(12);
        assertThat(cfg.actor()).isEqualTo("manager1");
        assertThat(cfg.toString()).doesNotContain("super-secret-password").contains("***");
    }

    @Test
    void consoleApp_handlesMalformedInputsAndDomainErrorsWithoutCrashing() {
        InMemoryTestStore store = new InMemoryTestStore();
        Clock clock = Clock.fixed(Instant.parse("2026-11-01T10:00:00Z"), ZoneOffset.UTC);
        AuditService auditService = new AuditService(store.auditLogDao, clock);
        CustomerService customerService = new CustomerService(store.customerDao, auditService, store, clock);
        ProductService productService = new ProductService(store.productDao, auditService, store, clock);
        OrderService orderService = new OrderService(store.orderDao, store.customerDao, store.productDao, auditService, store, clock);
        PaymentService paymentService = new PaymentService(store.orderDao, store.paymentDao, auditService, store, clock);
        StockReceiptService stockService = new StockReceiptService(
                store.productDao, store.stockReceiptDao, auditService, store, new StockCsvParser(), clock);
        ReportService reportService = new ReportService(store.orderDao, store.productDao);
        PriceCheckService priceCheckService = new PriceCheckService(
                store.productDao, new SimulatedSupplierQuoteClient(clock, 0L), PriceCheckService.DEFAULT_SUPPLIERS);

        productService.createProduct("SKU-1", "Coffee", "Beverages", new BigDecimal("24.00"), 10, 5, "seed");

        // Feed garbage menu options, bad numbers, non-existent order ID, price check, and exit
        String scriptedInput = String.join("\n",
                "abc",
                "99",
                "3",
                "2",
                "not-a-number",
                "999",
                "7",
                "8",
                "0"
        ) + "\n";

        StringWriter output = new StringWriter();
        ConsoleApp app = new ConsoleApp(
                customerService,
                productService,
                orderService,
                paymentService,
                stockService,
                reportService,
                priceCheckService,
                auditService,
                new ReportCsvExporter(),
                new BufferedReader(new StringReader(scriptedInput)),
                new PrintWriter(output, true),
                "test-operator"
        );
        app.run();

        String consoleText = output.toString();
        assertThat(consoleText).contains("Invalid integer");
        assertThat(consoleText).contains("Order not found");
        assertThat(consoleText).contains("Completed in");
        assertThat(consoleText).contains("Goodbye!");
        assertThat(consoleText).doesNotContain("Exception", "SELECT ", "INSERT ");
    }
}
