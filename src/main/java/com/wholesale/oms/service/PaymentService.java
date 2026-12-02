package com.wholesale.oms.service;

import com.wholesale.oms.dao.OrderDao;
import com.wholesale.oms.dao.PaymentDao;
import com.wholesale.oms.dao.TransactionManager;
import com.wholesale.oms.exception.InvalidStatusTransitionException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.model.CashPayment;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderStatus;
import com.wholesale.oms.model.Payment;
import com.wholesale.oms.model.PaymentMethod;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Records payments against orders and transitions NEW orders to PAID once fully settled.
 */
public class PaymentService {

    private final OrderDao orderDao;
    private final PaymentDao paymentDao;
    private final AuditService auditService;
    private final TransactionManager txManager;
    private final Clock clock;

    public PaymentService(
            OrderDao orderDao,
            PaymentDao paymentDao,
            AuditService auditService,
            TransactionManager txManager,
            Clock clock
    ) {
        this.orderDao = orderDao;
        this.paymentDao = paymentDao;
        this.auditService = auditService;
        this.txManager = txManager;
        this.clock = clock;
    }

    public Payment recordPayment(long orderId, PaymentMethod method, BigDecimal amount, String actor) {
        Objects.requireNonNull(method, "Payment method is required");
        BigDecimal cleanAmount = InputValidator.validateMoney(amount, "Payment amount", false);
        if (method instanceof CashPayment cash && cash.tenderedAmount().compareTo(cleanAmount) < 0) {
            throw new ValidationException("Cash tendered amount cannot be less than payment amount");
        }

        return txManager.inTransaction(() -> {
            Order order = orderDao.findByIdForUpdate(orderId)
                    .orElseThrow(() -> new NotFoundException("Order not found: id=" + orderId));

            if (order.status() != OrderStatus.NEW) {
                throw new InvalidStatusTransitionException(
                        "Payments can only be recorded for NEW orders (order id=" + orderId + " is " + order.status() + ")");
            }

            BigDecimal alreadyPaid = paymentDao.sumPaidForOrder(orderId);
            BigDecimal remaining = order.totalAmount().subtract(alreadyPaid);
            if (cleanAmount.compareTo(remaining) > 0) {
                throw new ValidationException("Payment amount " + cleanAmount.toPlainString()
                        + " exceeds remaining balance " + remaining.toPlainString());
            }

            Instant now = clock.instant();
            Payment payment = paymentDao.insert(orderId, method, cleanAmount, now);
            auditService.record(actor, "PAYMENT_RECORDED", "PAYMENT", String.valueOf(payment.id()),
                    "Order id=" + orderId + ", method=" + method.type() + ", amount=" + cleanAmount.toPlainString()
                            + ", ref=" + method.referenceCode());

            BigDecimal newTotalPaid = alreadyPaid.add(cleanAmount);
            if (newTotalPaid.compareTo(order.totalAmount()) >= 0) {
                if (!order.status().canTransitionTo(OrderStatus.PAID)) {
                    throw new InvalidStatusTransitionException(
                            "Cannot transition order id=" + orderId + " from " + order.status() + " to PAID");
                }
                orderDao.updateStatus(orderId, OrderStatus.NEW, OrderStatus.PAID, now);
                auditService.record(actor, "ORDER_PAID", "ORDER", String.valueOf(orderId),
                        "Order fully settled (" + newTotalPaid.toPlainString() + ")");
            }

            return payment;
        });
    }

    public List<Payment> listPaymentsForOrder(long orderId) {
        if (orderDao.findById(orderId).isEmpty()) {
            throw new NotFoundException("Order not found: id=" + orderId);
        }
        return paymentDao.findByOrderId(orderId);
    }

    public BigDecimal getRemainingBalance(long orderId) {
        Order order = orderDao.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found: id=" + orderId));
        BigDecimal paid = paymentDao.sumPaidForOrder(orderId);
        BigDecimal remaining = order.totalAmount().subtract(paid);
        return remaining.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : remaining;
    }
}
