package com.wholesale.oms.service;

import com.wholesale.oms.dao.CustomerDao;
import com.wholesale.oms.dao.OrderDao;
import com.wholesale.oms.dao.ProductDao;
import com.wholesale.oms.dao.TransactionManager;
import com.wholesale.oms.exception.InvalidStatusTransitionException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.model.Customer;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLine;
import com.wholesale.oms.model.OrderLineRequest;
import com.wholesale.oms.model.OrderStatus;
import com.wholesale.oms.model.Product;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Order lifecycle service enforcing atomic stock decrements, order cancellations, and state transitions.
 */
public class OrderService {

    private final OrderDao orderDao;
    private final CustomerDao customerDao;
    private final ProductDao productDao;
    private final AuditService auditService;
    private final TransactionManager txManager;
    private final Clock clock;

    public OrderService(
            OrderDao orderDao,
            CustomerDao customerDao,
            ProductDao productDao,
            AuditService auditService,
            TransactionManager txManager,
            Clock clock
    ) {
        this.orderDao = orderDao;
        this.customerDao = customerDao;
        this.productDao = productDao;
        this.auditService = auditService;
        this.txManager = txManager;
        this.clock = clock;
    }

    public Order placeOrder(long customerId, List<OrderLineRequest> requestedLines, String actor) {
        if (requestedLines == null || requestedLines.isEmpty()) {
            throw new ValidationException("Order must contain at least one line item");
        }

        // Aggregate duplicate product requests and sort by productId to avoid lock-order deadlocks.
        Map<Long, Integer> consolidated = new TreeMap<>();
        for (OrderLineRequest req : requestedLines) {
            if (req == null) {
                throw new ValidationException("Order line cannot be null");
            }
            InputValidator.validatePositiveInt(req.quantity(), "Order quantity");
            consolidated.merge(req.productId(), req.quantity(), Integer::sum);
        }

        return txManager.inTransaction(() -> {
            Customer customer = customerDao.findById(customerId)
                    .orElseThrow(() -> new NotFoundException("Customer not found: id=" + customerId));
            if (!customer.active()) {
                throw new ValidationException("Inactive customer cannot place orders: " + customer.name());
            }

            Instant now = clock.instant();
            List<OrderLine> lines = new ArrayList<>();
            BigDecimal totalAmount = BigDecimal.ZERO;

            for (Map.Entry<Long, Integer> entry : consolidated.entrySet()) {
                long productId = entry.getKey();
                int qty = entry.getValue();

                Product product = productDao.findById(productId)
                        .orElseThrow(() -> new NotFoundException("Product not found: id=" + productId));
                productDao.decrementStock(productId, qty, now);

                BigDecimal unitPrice = product.price().setScale(2, RoundingMode.HALF_UP);
                BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
                totalAmount = totalAmount.add(lineTotal);

                lines.add(new OrderLine(
                        null,
                        null,
                        productId,
                        product.sku(),
                        product.name(),
                        product.category(),
                        qty,
                        unitPrice,
                        lineTotal
                ));
            }

            Order created = orderDao.insertOrder(
                    customerId,
                    OrderStatus.NEW,
                    totalAmount.setScale(2, RoundingMode.HALF_UP),
                    lines,
                    now
            );
            auditService.record(actor, "ORDER_PLACED", "ORDER", String.valueOf(created.id()),
                    "Placed order for customer id=" + customerId + ", lines=" + lines.size()
                            + ", total=" + created.totalAmount());
            return created;
        });
    }

    public Order cancelOrder(long orderId, String actor) {
        return txManager.inTransaction(() -> {
            Order order = orderDao.findByIdForUpdate(orderId)
                    .orElseThrow(() -> new NotFoundException("Order not found: id=" + orderId));
            if (!order.status().canTransitionTo(OrderStatus.CANCELLED)) {
                throw new InvalidStatusTransitionException(
                        "Only NEW orders can be cancelled (order id=" + orderId + " is " + order.status() + ")");
            }

            Instant now = clock.instant();
            orderDao.updateStatus(orderId, order.status(), OrderStatus.CANCELLED, now);

            for (OrderLine line : order.lines()) {
                productDao.incrementStock(line.productId(), line.quantity(), now);
            }

            auditService.record(actor, "ORDER_CANCELLED", "ORDER", String.valueOf(orderId),
                    "Cancelled NEW order and restored stock for " + order.lines().size() + " line(s)");

            return orderDao.findById(orderId)
                    .orElseThrow(() -> new NotFoundException("Order not found: id=" + orderId));
        });
    }

    public Order shipOrder(long orderId, String actor) {
        return txManager.inTransaction(() -> {
            Order order = orderDao.findByIdForUpdate(orderId)
                    .orElseThrow(() -> new NotFoundException("Order not found: id=" + orderId));
            if (!order.status().canTransitionTo(OrderStatus.SHIPPED)) {
                throw new InvalidStatusTransitionException(
                        "Cannot ship order id=" + orderId + " in status " + order.status() + "; order must be PAID");
            }

            Instant now = clock.instant();
            orderDao.updateStatus(orderId, order.status(), OrderStatus.SHIPPED, now);
            auditService.record(actor, "ORDER_SHIPPED", "ORDER", String.valueOf(orderId),
                    "Shipped order id=" + orderId);

            return orderDao.findById(orderId)
                    .orElseThrow(() -> new NotFoundException("Order not found: id=" + orderId));
        });
    }

    public Order getOrder(long orderId) {
        return orderDao.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found: id=" + orderId));
    }

    public List<Order> listOrders() {
        return orderDao.findAll();
    }
}
