package com.wholesale.oms.service;

import com.wholesale.oms.exception.InvalidStatusTransitionException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.fakes.InMemoryTestStore;
import com.wholesale.oms.model.CardPayment;
import com.wholesale.oms.model.CashPayment;
import com.wholesale.oms.model.Customer;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLineRequest;
import com.wholesale.oms.model.OrderStatus;
import com.wholesale.oms.model.Payment;
import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.UpiPayment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentServiceTest {

    private InMemoryTestStore store;
    private OrderService orderService;
    private PaymentService paymentService;
    private Order order;

    @BeforeEach
    void setUp() {
        store = new InMemoryTestStore();
        Clock clock = Clock.fixed(Instant.parse("2026-11-01T10:00:00Z"), ZoneOffset.UTC);
        AuditService auditService = new AuditService(store.auditLogDao, clock);
        CustomerService customerService = new CustomerService(store.customerDao, auditService, store, clock);
        ProductService productService = new ProductService(store.productDao, auditService, store, clock);
        orderService = new OrderService(store.orderDao, store.customerDao, store.productDao, auditService, store, clock);
        paymentService = new PaymentService(store.orderDao, store.paymentDao, auditService, store, clock);

        Customer c = customerService.createCustomer("BrightMart", "buy@bright.com", null, "staff");
        Product p = productService.createProduct("SKU-1", "Coffee", "Beverages", new BigDecimal("50.00"), 20, 5, "staff");
        order = orderService.placeOrder(c.id(), List.of(new OrderLineRequest(p.id(), 3)), "staff"); // 150.00
    }

    @Test
    void partialAndFullPayments_acrossSealedVariants_markOrderPaidWhenTotalReached() {
        Payment p1 = paymentService.recordPayment(order.id(),
                new CashPayment("RCPT-1", new BigDecimal("60.00")), new BigDecimal("50.00"), "cashier");
        assertThat(p1.method()).isInstanceOf(CashPayment.class);
        assertThat(orderService.getOrder(order.id()).status()).isEqualTo(OrderStatus.NEW);
        assertThat(paymentService.getRemainingBalance(order.id())).isEqualByComparingTo("100.00");

        Payment p2 = paymentService.recordPayment(order.id(),
                new UpiPayment("buyer@okaxis", "UPI-REF-1"), new BigDecimal("40.00"), "cashier");
        assertThat(p2.method()).isInstanceOf(UpiPayment.class);
        assertThat(orderService.getOrder(order.id()).status()).isEqualTo(OrderStatus.NEW);

        Payment p3 = paymentService.recordPayment(order.id(),
                new CardPayment("visa", "4242", "auth-77"), new BigDecimal("60.00"), "cashier");
        assertThat(p3.method()).isInstanceOf(CardPayment.class);
        assertThat(orderService.getOrder(order.id()).status()).isEqualTo(OrderStatus.PAID);
        assertThat(paymentService.listPaymentsForOrder(order.id())).hasSize(3);
        assertThat(paymentService.getRemainingBalance(order.id())).isEqualByComparingTo("0.00");
    }

    @Test
    void recordPayment_rejectsOverpaymentInsufficientCashAndNonNewOrders() {
        assertThatThrownBy(() -> paymentService.recordPayment(order.id(),
                new CashPayment("RCPT-1", new BigDecimal("20.00")), new BigDecimal("30.00"), "cashier"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("tendered");

        assertThatThrownBy(() -> paymentService.recordPayment(order.id(),
                new UpiPayment("buyer@okaxis", "UPI-1"), new BigDecimal("200.00"), "cashier"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("exceeds remaining balance");

        orderService.cancelOrder(order.id(), "staff");
        assertThatThrownBy(() -> paymentService.recordPayment(order.id(),
                new UpiPayment("buyer@okaxis", "UPI-2"), new BigDecimal("50.00"), "cashier"))
                .isInstanceOf(InvalidStatusTransitionException.class);

        assertThatThrownBy(() -> paymentService.listPaymentsForOrder(999L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void sealedPaymentConstructors_validateInstrumentFields() {
        assertThatThrownBy(() -> new CardPayment("VISA", "12AB", "AUTH1"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new UpiPayment("invalid-upi-id", "TX1"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new CashPayment(" ", new BigDecimal("10.00")))
                .isInstanceOf(ValidationException.class);
    }
}
