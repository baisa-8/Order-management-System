package com.wholesale.oms.app;

import com.wholesale.oms.config.AppConfig;
import com.wholesale.oms.config.DataSourceFactory;
import com.wholesale.oms.dao.jdbc.JdbcAuditLogDao;
import com.wholesale.oms.dao.jdbc.JdbcCustomerDao;
import com.wholesale.oms.dao.jdbc.JdbcOrderDao;
import com.wholesale.oms.dao.jdbc.JdbcPaymentDao;
import com.wholesale.oms.dao.jdbc.JdbcProductDao;
import com.wholesale.oms.dao.jdbc.JdbcStockReceiptDao;
import com.wholesale.oms.dao.jdbc.JdbcTransactionManager;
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
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;

/**
 * Application bootstrapper: loads configuration, opens one HikariCP DataSource,
 * wires DAOs and services, runs the console UI, and closes the pool cleanly on exit.
 */
public final class Main {

    static {
        try {
            Files.createDirectories(Path.of("logs"));
        } catch (IOException ignored) {
            // Fall back cleanly if logs directory cannot be created
        }
    }

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    private Main() {
    }

    public static void main(String[] args) {
        Path externalConfig = args.length > 0 ? Path.of(args[0]) : null;
        AppConfig config;
        try {
            config = AppConfig.load(externalConfig);
        } catch (RuntimeException ex) {
            System.err.println("Configuration error: " + ex.getMessage());
            System.err.println("Ensure OMS_DB_URL, OMS_DB_USER, and OMS_DB_PASSWORD are set (see .env.example).");
            log.error("Startup failed due to invalid configuration", ex);
            System.exit(1);
            return;
        }

        Clock clock = Clock.systemUTC();
        try (HikariDataSource dataSource = DataSourceFactory.create(config)) {
            JdbcTransactionManager txManager = new JdbcTransactionManager(dataSource);
            JdbcCustomerDao customerDao = new JdbcCustomerDao(txManager);
            JdbcProductDao productDao = new JdbcProductDao(txManager);
            JdbcOrderDao orderDao = new JdbcOrderDao(txManager);
            JdbcPaymentDao paymentDao = new JdbcPaymentDao(txManager);
            JdbcStockReceiptDao stockReceiptDao = new JdbcStockReceiptDao(txManager);
            JdbcAuditLogDao auditLogDao = new JdbcAuditLogDao(txManager);

            AuditService auditService = new AuditService(auditLogDao, clock);
            CustomerService customerService = new CustomerService(customerDao, auditService, txManager, clock);
            ProductService productService = new ProductService(productDao, auditService, txManager, clock);
            OrderService orderService = new OrderService(orderDao, customerDao, productDao, auditService, txManager, clock);
            PaymentService paymentService = new PaymentService(orderDao, paymentDao, auditService, txManager, clock);
            StockReceiptService stockReceiptService = new StockReceiptService(
                    productDao, stockReceiptDao, auditService, txManager, new StockCsvParser(), clock);
            ReportService reportService = new ReportService(orderDao, productDao);
            PriceCheckService priceCheckService = new PriceCheckService(
                    productDao,
                    new SimulatedSupplierQuoteClient(clock, 35L),
                    PriceCheckService.DEFAULT_SUPPLIERS
            );

            BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            PrintWriter out = new PrintWriter(System.out, true, StandardCharsets.UTF_8);

            ConsoleApp app = new ConsoleApp(
                    customerService,
                    productService,
                    orderService,
                    paymentService,
                    stockReceiptService,
                    reportService,
                    priceCheckService,
                    auditService,
                    new ReportCsvExporter(),
                    in,
                    out,
                    config.actor()
            );
            app.run();
        } catch (RuntimeException ex) {
            System.err.println("Unable to start Wholesale OMS: " + ex.getMessage());
            log.error("Fatal error running Wholesale OMS", ex);
            System.exit(1);
        }
    }
}
