package com.wholesale.oms.integration;

import com.wholesale.oms.config.AppConfig;
import com.wholesale.oms.config.DataSourceFactory;
import com.wholesale.oms.dao.jdbc.JdbcAuditLogDao;
import com.wholesale.oms.dao.jdbc.JdbcCustomerDao;
import com.wholesale.oms.dao.jdbc.JdbcOrderDao;
import com.wholesale.oms.dao.jdbc.JdbcPaymentDao;
import com.wholesale.oms.dao.jdbc.JdbcProductDao;
import com.wholesale.oms.dao.jdbc.JdbcStockReceiptDao;
import com.wholesale.oms.dao.jdbc.JdbcTransactionManager;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.testcontainers.containers.MySQLContainer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Base class for real-MySQL integration tests.
 * Uses an external test schema when OMS_TEST_DB_URL / -Doms.test.jdbc.url is configured;
 * otherwise manages a shared Testcontainers MySQL 8.4 container.
 */
public abstract class MySqlIntegrationTestBase {

    private static MySQLContainer<?> container;
    protected static HikariDataSource dataSource;
    protected static JdbcTransactionManager txManager;
    protected static JdbcCustomerDao customerDao;
    protected static JdbcProductDao productDao;
    protected static JdbcOrderDao orderDao;
    protected static JdbcPaymentDao paymentDao;
    protected static JdbcStockReceiptDao stockReceiptDao;
    protected static JdbcAuditLogDao auditLogDao;

    private static boolean schemaInitialized = false;

    @BeforeAll
    static void initDatabase() throws Exception {
        if (dataSource == null) {
            String externalUrl = propertyOrEnv("oms.test.jdbc.url", "OMS_TEST_DB_URL");
            String jdbcUrl;
            String user;
            String password;

            if (externalUrl != null && !externalUrl.isBlank()) {
                jdbcUrl = externalUrl.trim();
                user = propertyOrEnv("oms.test.jdbc.user", "OMS_TEST_DB_USER");
                password = propertyOrEnv("oms.test.jdbc.password", "OMS_TEST_DB_PASSWORD");
                if (user == null || user.isBlank()) {
                    user = "root";
                }
                if (password == null) {
                    password = "";
                }
            } else {
                container = new MySQLContainer<>("mysql:8.4")
                        .withDatabaseName("wholesale_oms_test")
                        .withUsername("oms_test")
                        .withPassword("oms_test_secret");
                container.start();
                jdbcUrl = container.getJdbcUrl() + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
                user = container.getUsername();
                password = container.getPassword();
            }

            AppConfig config = new AppConfig(jdbcUrl, user, password, 20, "it-runner", false);
            dataSource = DataSourceFactory.create(config);
            txManager = new JdbcTransactionManager(dataSource);
            customerDao = new JdbcCustomerDao(txManager);
            productDao = new JdbcProductDao(txManager);
            orderDao = new JdbcOrderDao(txManager);
            paymentDao = new JdbcPaymentDao(txManager);
            stockReceiptDao = new JdbcStockReceiptDao(txManager);
            auditLogDao = new JdbcAuditLogDao(txManager);
        }

        if (!schemaInitialized) {
            if (!tablesExist()) {
                executeClasspathSql("db/schema.sql");
            }
            schemaInitialized = true;
        }
    }

    @AfterAll
    static void shutdownPool() {
        // Keep singleton pool open across IT classes within same JVM fork; closed by JVM shutdown hook.
    }

    @BeforeEach
    void resetTables() throws SQLException {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DELETE FROM audit_logs");
            stmt.execute("DELETE FROM stock_receipt_lines");
            stmt.execute("DELETE FROM stock_receipts");
            stmt.execute("DELETE FROM payments");
            stmt.execute("DELETE FROM order_lines");
            stmt.execute("DELETE FROM orders");
            stmt.execute("DELETE FROM products");
            stmt.execute("DELETE FROM customers");
        }
    }

    private static boolean tablesExist() throws SQLException {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement();
             var rs = stmt.executeQuery(
                     "SELECT COUNT(*) FROM information_schema.tables "
                             + "WHERE table_schema = DATABASE() "
                             + "AND table_name IN ('customers','products','orders','order_lines','payments','stock_receipts','stock_receipt_lines','audit_logs')")) {
            return rs.next() && rs.getInt(1) == 8;
        }
    }

    protected static void loadSeedSql() throws IOException, SQLException {
        executeClasspathSql("db/seed.sql");
    }

    private static void executeClasspathSql(String resourcePath) throws IOException, SQLException {
        String sqlText;
        try (InputStream in = MySqlIntegrationTestBase.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IllegalStateException("Missing SQL resource on classpath: " + resourcePath);
            }
            sqlText = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        StringBuilder cleaned = new StringBuilder();
        for (String line : sqlText.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("--") && !trimmed.isEmpty()) {
                cleaned.append(line).append('\n');
            }
        }

        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            for (String statement : cleaned.toString().split(";")) {
                String s = statement.trim();
                if (!s.isEmpty()) {
                    stmt.execute(s);
                }
            }
        }
    }

    private static String propertyOrEnv(String propKey, String envKey) {
        String prop = System.getProperty(propKey);
        if (prop != null && !prop.isBlank()) {
            return prop;
        }
        return System.getenv(envKey);
    }
}
