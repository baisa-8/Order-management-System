package com.wholesale.oms.integration;

import com.wholesale.oms.exception.ConcurrentUpdateException;
import com.wholesale.oms.exception.OutOfStockException;
import com.wholesale.oms.model.Customer;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLineRequest;
import com.wholesale.oms.model.Product;
import com.wholesale.oms.service.AuditService;
import com.wholesale.oms.service.CustomerService;
import com.wholesale.oms.service.OrderService;
import com.wholesale.oms.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrencyIT extends MySqlIntegrationTestBase {

    private CustomerService customerService;
    private ProductService productService;
    private OrderService orderService;

    @BeforeEach
    void initServices() {
        Clock clock = Clock.systemUTC();
        AuditService auditService = new AuditService(auditLogDao, clock);
        customerService = new CustomerService(customerDao, auditService, txManager, clock);
        productService = new ProductService(productDao, auditService, txManager, clock);
        orderService = new OrderService(orderDao, customerDao, productDao, auditService, txManager, clock);
    }

    @Test
    void concurrentOrdersForLastUnits_neverOversellStock() throws Exception {
        Customer customer = customerService.createCustomer("Race Buyer", "race@example.com", null, "setup");
        Product limitedProduct = productService.createProduct(
                "SKU-RACE-1", "Limited Stock Item", "Beverages", new BigDecimal("19.99"), 5, 2, "setup");

        int threads = 16;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger outOfStock = new AtomicInteger();

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final int workerIdx = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    startGate.await();
                    try {
                        orderService.placeOrder(customer.id(),
                                List.of(new OrderLineRequest(limitedProduct.id(), 1)), "worker-" + workerIdx);
                        succeeded.incrementAndGet();
                    } catch (OutOfStockException e) {
                        outOfStock.incrementAndGet();
                    }
                    return null;
                }));
            }
            ready.await();
            startGate.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        }

        Product after = productService.getById(limitedProduct.id());
        List<Order> allOrders = orderService.listOrders();
        int totalOrderedUnits = allOrders.stream()
                .flatMap(o -> o.lines().stream())
                .mapToInt(l -> l.quantity())
                .sum();

        assertThat(succeeded.get()).isEqualTo(5);
        assertThat(outOfStock.get()).isEqualTo(11);
        assertThat(after.stockQty()).isZero();
        assertThat(totalOrderedUnits).isEqualTo(5);
    }

    @Test
    void concurrentPriceUpdates_withSameVersion_allowOnlyOneWinner() throws Exception {
        Product product = productService.createProduct(
                "SKU-LOCK-1", "Priced Item", "Pantry", new BigDecimal("50.00"), 20, 5, "setup");

        int threads = 10;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger conflicted = new AtomicInteger();

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final BigDecimal nextPrice = new BigDecimal("55.00").add(BigDecimal.valueOf(i));
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    startGate.await();
                    try {
                        productService.adjustPrice(product.id(), nextPrice, product.version(), "pricer");
                        succeeded.incrementAndGet();
                    } catch (ConcurrentUpdateException e) {
                        conflicted.incrementAndGet();
                    }
                    return null;
                }));
            }
            ready.await();
            startGate.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        }

        assertThat(succeeded.get()).isEqualTo(1);
        assertThat(conflicted.get()).isEqualTo(threads - 1);
        assertThat(productService.getById(product.id()).version()).isEqualTo(1L);
    }
}
