package com.wholesale.oms.service;

import com.wholesale.oms.exception.InvalidStatusTransitionException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.OutOfStockException;
import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.fakes.InMemoryTestStore;
import com.wholesale.oms.model.CardPayment;
import com.wholesale.oms.model.Customer;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLineRequest;
import com.wholesale.oms.model.OrderStatus;
import com.wholesale.oms.model.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderServiceTest {

    private InMemoryTestStore store;
    private CustomerService customerService;
    private ProductService productService;
    private OrderService orderService;
    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        store = new InMemoryTestStore();
        Clock clock = Clock.fixed(Instant.parse("2026-11-01T10:00:00Z"), ZoneOffset.UTC);
        AuditService auditService = new AuditService(store.auditLogDao, clock);
        customerService = new CustomerService(store.customerDao, auditService, store, clock);
        productService = new ProductService(store.productDao, auditService, store, clock);
        orderService = new OrderService(store.orderDao, store.customerDao, store.productDao, auditService, store, clock);
        paymentService = new PaymentService(store.orderDao, store.paymentDao, auditService, store, clock);
    }

    @Test
    void placeOrder_consolidatesLinesDecrementsStockAndCalculatesTotal() {
        Customer c = customerService.createCustomer("Acme", "orders@acme.com", null, "staff");
        Product p1 = productService.createProduct("SKU-1", "Coffee", "Beverages", new BigDecimal("20.00"), 15, 5, "staff");
        Product p2 = productService.createProduct("SKU-2", "Tea", "Beverages", new BigDecimal("10.00"), 8, 2, "staff");

        Order order = orderService.placeOrder(c.id(), List.of(
                new OrderLineRequest(p1.id(), 2),
                new OrderLineRequest(p2.id(), 3),
                new OrderLineRequest(p1.id(), 1)
        ), "staff");

        assertThat(order.status()).isEqualTo(OrderStatus.NEW);
        assertThat(order.totalAmount()).isEqualByComparingTo("90.00");
        assertThat(order.lines()).hasSize(2);
        assertThat(productService.getById(p1.id()).stockQty()).isEqualTo(12);
        assertThat(productService.getById(p2.id()).stockQty()).isEqualTo(5);
    }

    @Test
    void placeOrder_rollsBackEarlierLinesWhenLaterLineIsOutOfStock() {
        Customer c = customerService.createCustomer("Acme", "orders@acme.com", null, "staff");
        Product p1 = productService.createProduct("SKU-1", "Coffee", "Beverages", new BigDecimal("20.00"), 15, 5, "staff");
        Product p2 = productService.createProduct("SKU-2", "Tea", "Beverages", new BigDecimal("10.00"), 2, 2, "staff");

        assertThatThrownBy(() -> orderService.placeOrder(c.id(), List.of(
                new OrderLineRequest(p1.id(), 5),
                new OrderLineRequest(p2.id(), 5)
        ), "staff")).isInstanceOf(OutOfStockException.class);

        assertThat(productService.getById(p1.id()).stockQty()).isEqualTo(15);
        assertThat(productService.getById(p2.id()).stockQty()).isEqualTo(2);
        assertThat(orderService.listOrders()).isEmpty();
    }

    @Test
    void cancelNewOrder_restoresStockAndRejectsInvalidTransitions() {
        Customer c = customerService.createCustomer("Acme", "orders@acme.com", null, "staff");
        Product p1 = productService.createProduct("SKU-1", "Coffee", "Beverages", new BigDecimal("25.00"), 10, 2, "staff");

        Order order = orderService.placeOrder(c.id(), List.of(new OrderLineRequest(p1.id(), 4)), "staff");
        assertThat(productService.getById(p1.id()).stockQty()).isEqualTo(6);

        Order cancelled = orderService.cancelOrder(order.id(), "staff");
        assertThat(cancelled.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(productService.getById(p1.id()).stockQty()).isEqualTo(10);

        assertThatThrownBy(() -> orderService.cancelOrder(order.id(), "staff"))
                .isInstanceOf(InvalidStatusTransitionException.class);
        assertThatThrownBy(() -> orderService.shipOrder(order.id(), "staff"))
                .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    void shipPaidOrder_enforcesStateMachineTransitions() {
        Customer c = customerService.createCustomer("Acme", "orders@acme.com", null, "staff");
        Product p1 = productService.createProduct("SKU-1", "Coffee", "Beverages", new BigDecimal("25.00"), 10, 2, "staff");
        Order order = orderService.placeOrder(c.id(), List.of(new OrderLineRequest(p1.id(), 2)), "staff");

        assertThatThrownBy(() -> orderService.shipOrder(order.id(), "staff"))
                .isInstanceOf(InvalidStatusTransitionException.class);

        paymentService.recordPayment(order.id(), new CardPayment("VISA", "1234", "AUTH01"), new BigDecimal("50.00"), "staff");

        assertThatThrownBy(() -> orderService.cancelOrder(order.id(), "staff"))
                .isInstanceOf(InvalidStatusTransitionException.class);

        Order shipped = orderService.shipOrder(order.id(), "staff");
        assertThat(shipped.status()).isEqualTo(OrderStatus.SHIPPED);

        assertThatThrownBy(() -> orderService.shipOrder(order.id(), "staff"))
                .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    void placeOrder_rejectsInactiveCustomerAndInvalidRequests() {
        Customer c = customerService.createCustomer("Inactive Co", "old@acme.com", null, "staff");
        customerService.deactivateCustomer(c.id(), "staff");
        Product p1 = productService.createProduct("SKU-1", "Coffee", "Beverages", new BigDecimal("25.00"), 10, 2, "staff");

        assertThatThrownBy(() -> orderService.placeOrder(c.id(), List.of(new OrderLineRequest(p1.id(), 1)), "staff"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Inactive customer");
        assertThatThrownBy(() -> orderService.placeOrder(c.id(), List.of(), "staff"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> orderService.getOrder(999L))
                .isInstanceOf(NotFoundException.class);
    }
}
