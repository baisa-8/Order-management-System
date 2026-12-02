package com.wholesale.oms.fakes;

import com.wholesale.oms.dao.AuditLogDao;
import com.wholesale.oms.dao.CustomerDao;
import com.wholesale.oms.dao.OrderDao;
import com.wholesale.oms.dao.PaymentDao;
import com.wholesale.oms.dao.ProductDao;
import com.wholesale.oms.dao.StockReceiptDao;
import com.wholesale.oms.dao.TransactionManager;
import com.wholesale.oms.exception.ConcurrentUpdateException;
import com.wholesale.oms.exception.DuplicateEntityException;
import com.wholesale.oms.exception.InvalidStatusTransitionException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.OutOfStockException;
import com.wholesale.oms.model.AuditLogEntry;
import com.wholesale.oms.model.Customer;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLine;
import com.wholesale.oms.model.OrderStatus;
import com.wholesale.oms.model.Payment;
import com.wholesale.oms.model.PaymentMethod;
import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.StockReceipt;
import com.wholesale.oms.model.StockReceiptLine;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * In-memory fake DAOs with snapshot-based transaction rollback for fast, deterministic unit tests.
 */
public class InMemoryTestStore implements TransactionManager {

    final Map<Long, Customer> customers = new LinkedHashMap<>();
    final Map<Long, Product> products = new LinkedHashMap<>();
    final Map<Long, Order> orders = new LinkedHashMap<>();
    final Map<Long, Payment> payments = new LinkedHashMap<>();
    final Map<Long, StockReceipt> stockReceipts = new LinkedHashMap<>();
    final List<AuditLogEntry> auditLogs = new ArrayList<>();

    private final AtomicLong customerSeq = new AtomicLong(1);
    private final AtomicLong productSeq = new AtomicLong(1);
    private final AtomicLong orderSeq = new AtomicLong(1);
    private final AtomicLong orderLineSeq = new AtomicLong(1);
    private final AtomicLong paymentSeq = new AtomicLong(1);
    private final AtomicLong receiptSeq = new AtomicLong(1);
    private final AtomicLong receiptLineSeq = new AtomicLong(1);
    private final AtomicLong auditSeq = new AtomicLong(1);

    private boolean inTx = false;

    public final CustomerDao customerDao = new FakeCustomerDao();
    public final ProductDao productDao = new FakeProductDao();
    public final OrderDao orderDao = new FakeOrderDao();
    public final PaymentDao paymentDao = new FakePaymentDao();
    public final StockReceiptDao stockReceiptDao = new FakeStockReceiptDao();
    public final AuditLogDao auditLogDao = new FakeAuditLogDao();

    @Override
    public synchronized <T> T inTransaction(Supplier<T> work) {
        if (inTx) {
            return work.get();
        }
        Map<Long, Customer> snapCustomers = new LinkedHashMap<>(customers);
        Map<Long, Product> snapProducts = new LinkedHashMap<>(products);
        Map<Long, Order> snapOrders = new LinkedHashMap<>(orders);
        Map<Long, Payment> snapPayments = new LinkedHashMap<>(payments);
        Map<Long, StockReceipt> snapReceipts = new LinkedHashMap<>(stockReceipts);
        List<AuditLogEntry> snapAudit = new ArrayList<>(auditLogs);

        inTx = true;
        try {
            return work.get();
        } catch (RuntimeException ex) {
            customers.clear();
            customers.putAll(snapCustomers);
            products.clear();
            products.putAll(snapProducts);
            orders.clear();
            orders.putAll(snapOrders);
            payments.clear();
            payments.putAll(snapPayments);
            stockReceipts.clear();
            stockReceipts.putAll(snapReceipts);
            auditLogs.clear();
            auditLogs.addAll(snapAudit);
            throw ex;
        } finally {
            inTx = false;
        }
    }

    public List<AuditLogEntry> allAuditLogs() {
        return List.copyOf(auditLogs);
    }

    private class FakeCustomerDao implements CustomerDao {
        @Override
        public Customer insert(String name, String email, String phone, Instant now) {
            boolean emailExists = customers.values().stream()
                    .anyMatch(c -> c.email().equalsIgnoreCase(email));
            if (emailExists) {
                throw new DuplicateEntityException("A customer with that email already exists");
            }
            long id = customerSeq.getAndIncrement();
            Customer created = new Customer(id, name, email, phone, true, now, now);
            customers.put(id, created);
            return created;
        }

        @Override
        public Customer update(long id, String name, String email, String phone, Instant now) {
            Customer existing = customers.get(id);
            if (existing == null) {
                throw new NotFoundException("Customer not found: id=" + id);
            }
            boolean emailUsedByOther = customers.values().stream()
                    .anyMatch(c -> c.id() != id && c.email().equalsIgnoreCase(email));
            if (emailUsedByOther) {
                throw new DuplicateEntityException("A customer with that email already exists");
            }
            Customer updated = new Customer(id, name, email, phone, existing.active(), existing.createdAt(), now);
            customers.put(id, updated);
            return updated;
        }

        @Override
        public Customer deactivate(long id, Instant now) {
            Customer existing = customers.get(id);
            if (existing == null) {
                throw new NotFoundException("Customer not found: id=" + id);
            }
            Customer updated = new Customer(
                    id, existing.name(), existing.email(), existing.phone(), false, existing.createdAt(), now);
            customers.put(id, updated);
            return updated;
        }

        @Override
        public Optional<Customer> findById(long id) {
            return Optional.ofNullable(customers.get(id));
        }

        @Override
        public Optional<Customer> findByEmail(String email) {
            return customers.values().stream()
                    .filter(c -> c.email().equalsIgnoreCase(email))
                    .findFirst();
        }

        @Override
        public List<Customer> search(String query) {
            String q = query.toLowerCase(Locale.ROOT);
            return customers.values().stream()
                    .filter(c -> c.name().toLowerCase(Locale.ROOT).contains(q)
                            || c.email().toLowerCase(Locale.ROOT).contains(q))
                    .toList();
        }

        @Override
        public List<Customer> findAll() {
            return List.copyOf(customers.values());
        }
    }

    private class FakeProductDao implements ProductDao {
        @Override
        public Product insert(String sku, String name, String category, BigDecimal price, int stockQty, int reorderLevel, Instant now) {
            boolean skuExists = products.values().stream().anyMatch(p -> p.sku().equalsIgnoreCase(sku));
            if (skuExists) {
                throw new DuplicateEntityException("A product with that SKU already exists");
            }
            long id = productSeq.getAndIncrement();
            Product created = new Product(id, sku, name, category, price, stockQty, reorderLevel, 0L, now, now);
            products.put(id, created);
            return created;
        }

        @Override
        public Optional<Product> findById(long id) {
            return Optional.ofNullable(products.get(id));
        }

        @Override
        public Optional<Product> findBySku(String sku) {
            return products.values().stream().filter(p -> p.sku().equalsIgnoreCase(sku)).findFirst();
        }

        @Override
        public List<Product> findAll() {
            return List.copyOf(products.values());
        }

        @Override
        public List<Product> findLowStock() {
            return products.values().stream()
                    .filter(Product::isLowStock)
                    .sorted(Comparator.comparingInt(Product::stockQty).thenComparing(Product::sku))
                    .toList();
        }

        @Override
        public Product updatePriceWithOptimisticLock(long id, BigDecimal newPrice, long expectedVersion, Instant now) {
            Product existing = products.get(id);
            if (existing == null) {
                throw new NotFoundException("Product not found: id=" + id);
            }
            if (existing.version() != expectedVersion) {
                throw new ConcurrentUpdateException("Product id=" + id + " was modified concurrently");
            }
            Product updated = new Product(
                    id, existing.sku(), existing.name(), existing.category(), newPrice,
                    existing.stockQty(), existing.reorderLevel(), existing.version() + 1,
                    existing.createdAt(), now);
            products.put(id, updated);
            return updated;
        }

        @Override
        public void decrementStock(long productId, int quantity, Instant now) {
            Product existing = products.get(productId);
            if (existing == null) {
                throw new NotFoundException("Product not found: id=" + productId);
            }
            if (existing.stockQty() < quantity) {
                throw new OutOfStockException("Insufficient stock for SKU " + existing.sku());
            }
            products.put(productId, new Product(
                    productId, existing.sku(), existing.name(), existing.category(), existing.price(),
                    existing.stockQty() - quantity, existing.reorderLevel(), existing.version() + 1,
                    existing.createdAt(), now));
        }

        @Override
        public void incrementStock(long productId, int quantity, Instant now) {
            Product existing = products.get(productId);
            if (existing == null) {
                throw new NotFoundException("Product not found: id=" + productId);
            }
            products.put(productId, new Product(
                    productId, existing.sku(), existing.name(), existing.category(), existing.price(),
                    existing.stockQty() + quantity, existing.reorderLevel(), existing.version() + 1,
                    existing.createdAt(), now));
        }
    }

    private class FakeOrderDao implements OrderDao {
        @Override
        public Order insertOrder(long customerId, OrderStatus status, BigDecimal totalAmount, List<OrderLine> lines, Instant now) {
            Customer customer = customers.get(customerId);
            if (customer == null) {
                throw new NotFoundException("Customer not found: id=" + customerId);
            }
            long orderId = orderSeq.getAndIncrement();
            List<OrderLine> savedLines = lines.stream()
                    .map(l -> new OrderLine(orderLineSeq.getAndIncrement(), orderId, l.productId(),
                            l.sku(), l.productName(), l.category(), l.quantity(), l.unitPrice(), l.lineTotal()))
                    .toList();
            Order order = new Order(orderId, customerId, customer.name(), status, totalAmount, now, now, savedLines);
            orders.put(orderId, order);
            return order;
        }

        @Override
        public Optional<Order> findById(long id) {
            return Optional.ofNullable(orders.get(id));
        }

        @Override
        public Optional<Order> findByIdForUpdate(long id) {
            return findById(id);
        }

        @Override
        public List<Order> findAll() {
            return List.copyOf(orders.values());
        }

        @Override
        public void updateStatus(long orderId, OrderStatus expectedCurrent, OrderStatus nextStatus, Instant now) {
            Order existing = orders.get(orderId);
            if (existing == null) {
                throw new NotFoundException("Order not found: id=" + orderId);
            }
            if (existing.status() != expectedCurrent) {
                throw new InvalidStatusTransitionException(
                        "Cannot transition order id=" + orderId + " from " + existing.status() + " to " + nextStatus);
            }
            orders.put(orderId, new Order(
                    existing.id(), existing.customerId(), existing.customerName(),
                    nextStatus, existing.totalAmount(), existing.createdAt(), now, existing.lines()));
        }
    }

    private class FakePaymentDao implements PaymentDao {
        @Override
        public Payment insert(long orderId, PaymentMethod method, BigDecimal amount, Instant paidAt) {
            long id = paymentSeq.getAndIncrement();
            Payment p = new Payment(id, orderId, method, amount, paidAt);
            payments.put(id, p);
            return p;
        }

        @Override
        public List<Payment> findByOrderId(long orderId) {
            return payments.values().stream()
                    .filter(p -> p.orderId() == orderId)
                    .toList();
        }

        @Override
        public BigDecimal sumPaidForOrder(long orderId) {
            return payments.values().stream()
                    .filter(p -> p.orderId() == orderId)
                    .map(Payment::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    private class FakeStockReceiptDao implements StockReceiptDao {
        @Override
        public StockReceipt insert(String sourceFile, int appliedLines, int rejectedLines, String receivedBy,
                                   Instant receivedAt, List<StockReceiptLine> lines) {
            long id = receiptSeq.getAndIncrement();
            List<StockReceiptLine> savedLines = lines.stream()
                    .map(l -> new StockReceiptLine(receiptLineSeq.getAndIncrement(), id, l.productId(),
                            l.sku(), l.quantity(), l.reference()))
                    .toList();
            StockReceipt sr = new StockReceipt(id, sourceFile, appliedLines, rejectedLines, receivedBy, receivedAt, savedLines);
            stockReceipts.put(id, sr);
            return sr;
        }

        @Override
        public List<StockReceipt> findRecent(int limit) {
            return stockReceipts.values().stream()
                    .sorted(Comparator.comparing(StockReceipt::receivedAt).reversed())
                    .limit(limit)
                    .toList();
        }
    }

    private class FakeAuditLogDao implements AuditLogDao {
        @Override
        public AuditLogEntry insert(String actor, String action, String entityType, String entityId,
                                    String details, Instant occurredAt) {
            AuditLogEntry entry = new AuditLogEntry(
                    auditSeq.getAndIncrement(), actor, action, entityType, entityId, details, occurredAt);
            auditLogs.add(entry);
            return entry;
        }

        @Override
        public List<AuditLogEntry> findRecent(int limit) {
            return auditLogs.stream()
                    .sorted(Comparator.comparing(AuditLogEntry::occurredAt).reversed())
                    .limit(limit)
                    .toList();
        }

        @Override
        public List<AuditLogEntry> findByEntity(String entityType, String entityId) {
            return auditLogs.stream()
                    .filter(a -> a.entityType().equals(entityType) && a.entityId().equals(entityId))
                    .toList();
        }
    }
}
