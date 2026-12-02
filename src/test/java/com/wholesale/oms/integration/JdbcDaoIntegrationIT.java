package com.wholesale.oms.integration;

import com.wholesale.oms.exception.ConcurrentUpdateException;
import com.wholesale.oms.exception.DuplicateEntityException;
import com.wholesale.oms.exception.OutOfStockException;
import com.wholesale.oms.io.StockCsvParser;
import com.wholesale.oms.model.CardPayment;
import com.wholesale.oms.model.CashPayment;
import com.wholesale.oms.model.Customer;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLineRequest;
import com.wholesale.oms.model.OrderStatus;
import com.wholesale.oms.model.Payment;
import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.StockImportReport;
import com.wholesale.oms.model.UpiPayment;
import com.wholesale.oms.service.AuditService;
import com.wholesale.oms.service.CustomerService;
import com.wholesale.oms.service.OrderService;
import com.wholesale.oms.service.PaymentService;
import com.wholesale.oms.service.ProductService;
import com.wholesale.oms.service.StockReceiptService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdbcDaoIntegrationIT extends MySqlIntegrationTestBase {

    @TempDir
    Path tempDir;

    private AuditService auditService;
    private CustomerService customerService;
    private ProductService productService;
    private OrderService orderService;
    private PaymentService paymentService;
    private StockReceiptService stockReceiptService;

    @BeforeEach
    void initServices() {
        Clock clock = Clock.systemUTC();
        auditService = new AuditService(auditLogDao, clock);
        customerService = new CustomerService(customerDao, auditService, txManager, clock);
        productService = new ProductService(productDao, auditService, txManager, clock);
        orderService = new OrderService(orderDao, customerDao, productDao, auditService, txManager, clock);
        paymentService = new PaymentService(orderDao, paymentDao, auditService, txManager, clock);
        stockReceiptService = new StockReceiptService(
                productDao, stockReceiptDao, auditService, txManager, new StockCsvParser(), clock);
    }

    @Test
    void customerAndProductDaos_enforceUniquenessSearchAndOptimisticLocking() {
        Customer c = customerService.createCustomer("Acme Retail", "orders@acme.example", "+1-555-0100", "alice");
        assertThatThrownBy(() -> customerService.createCustomer("Other", "ORDERS@acme.example", null, "alice"))
                .isInstanceOf(DuplicateEntityException.class);

        customerService.updateCustomer(c.id(), "Acme Wholesale", "buying@acme.example", "+1-555-0199", "alice");
        assertThat(customerService.searchCustomers("Wholesale")).hasSize(1);
        customerService.deactivateCustomer(c.id(), "alice");
        assertThat(customerService.getCustomer(c.id()).active()).isFalse();

        Product p = productService.createProduct("SKU-IT-1", "Coffee Beans", "Beverages",
                new BigDecimal("24.00"), 10, 15, "alice");
        assertThatThrownBy(() -> productService.createProduct("SKU-IT-1", "Dup", "Beverages",
                new BigDecimal("10.00"), 1, 1, "alice"))
                .isInstanceOf(DuplicateEntityException.class);
        assertThat(productService.listLowStock()).extracting(Product::sku).containsExactly("SKU-IT-1");

        Product updated = productService.adjustPrice(p.id(), new BigDecimal("26.50"), p.version(), "alice");
        assertThat(updated.version()).isEqualTo(1L);
        assertThatThrownBy(() -> productService.adjustPrice(p.id(), new BigDecimal("27.00"), 0L, "bob"))
                .isInstanceOf(ConcurrentUpdateException.class);
    }

    @Test
    void orderTransaction_rollsBackCompletelyWhenSecondLineIsOutOfStock() {
        Customer c = customerService.createCustomer("Acme Retail", "orders@acme.example", null, "alice");
        Product p1 = productService.createProduct("SKU-1", "Coffee", "Beverages", new BigDecimal("20.00"), 10, 2, "alice");
        Product p2 = productService.createProduct("SKU-2", "Tea", "Beverages", new BigDecimal("15.00"), 2, 2, "alice");

        int auditCountBefore = auditService.listRecent(100).size();

        assertThatThrownBy(() -> orderService.placeOrder(c.id(), List.of(
                new OrderLineRequest(p1.id(), 4),
                new OrderLineRequest(p2.id(), 5)
        ), "alice")).isInstanceOf(OutOfStockException.class);

        // First product stock must be completely untouched and zero order rows persisted
        assertThat(productService.getById(p1.id()).stockQty()).isEqualTo(10);
        assertThat(productService.getById(p2.id()).stockQty()).isEqualTo(2);
        assertThat(orderService.listOrders()).isEmpty();
        assertThat(auditService.listRecent(100)).hasSize(auditCountBefore);
    }

    @Test
    void orderLifecycle_paymentsAndStockReceiptImport_persistCorrectlyInMysql() throws IOException {
        Customer c = customerService.createCustomer("BrightMart", "buy@bright.example", null, "alice");
        Product p1 = productService.createProduct("SKU-BEV-1", "Coffee", "Beverages", new BigDecimal("25.00"), 20, 5, "alice");

        Order order = orderService.placeOrder(c.id(), List.of(new OrderLineRequest(p1.id(), 4)), "alice"); // 100.00
        assertThat(productService.getById(p1.id()).stockQty()).isEqualTo(16);

        // Cancel restores stock
        Order cancelled = orderService.cancelOrder(order.id(), "alice");
        assertThat(cancelled.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(productService.getById(p1.id()).stockQty()).isEqualTo(20);

        // Place another order and pay with all three sealed PaymentMethod variants
        Order order2 = orderService.placeOrder(c.id(), List.of(new OrderLineRequest(p1.id(), 4)), "alice"); // 100.00
        paymentService.recordPayment(order2.id(), new CashPayment("RCPT-1", new BigDecimal("30.00")),
                new BigDecimal("30.00"), "cashier");
        paymentService.recordPayment(order2.id(), new CardPayment("VISA", "4242", "AUTH-9"),
                new BigDecimal("40.00"), "cashier");
        paymentService.recordPayment(order2.id(), new UpiPayment("buyer@okaxis", "UPI-9"),
                new BigDecimal("30.00"), "cashier");

        List<Payment> payments = paymentService.listPaymentsForOrder(order2.id());
        assertThat(payments).hasSize(3);
        assertThat(payments.get(0).method()).isInstanceOf(CashPayment.class);
        assertThat(payments.get(1).method()).isInstanceOf(CardPayment.class);
        assertThat(payments.get(2).method()).isInstanceOf(UpiPayment.class);
        assertThat(orderService.getOrder(order2.id()).status()).isEqualTo(OrderStatus.PAID);

        Order shipped = orderService.shipOrder(order2.id(), "warehouse");
        assertThat(shipped.status()).isEqualTo(OrderStatus.SHIPPED);

        Path csv = tempDir.resolve("stock.csv");
        Files.writeString(csv, "sku,quantity,reference\nSKU-BEV-1,10,PO-500\nBAD-SKU,5,PO-501\n");
        StockImportReport importReport = stockReceiptService.importFromCsv(csv, "receiver");
        assertThat(importReport.appliedCount()).isEqualTo(1);
        assertThat(importReport.rejections()).hasSize(1);
        assertThat(productService.getById(p1.id()).stockQty()).isEqualTo(26);
        assertThat(stockReceiptService.listRecentReceipts(5)).hasSize(1);
        assertThat(auditService.findByEntity("ORDER", String.valueOf(order2.id()))).isNotEmpty();
    }
}
