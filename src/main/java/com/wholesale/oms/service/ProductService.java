package com.wholesale.oms.service;

import com.wholesale.oms.dao.ProductDao;
import com.wholesale.oms.dao.TransactionManager;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.model.Product;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Product catalog service supporting creation, optimistic-locked price adjustments, and low-stock queries.
 */
public class ProductService {

    private final ProductDao productDao;
    private final AuditService auditService;
    private final TransactionManager txManager;
    private final Clock clock;

    public ProductService(
            ProductDao productDao,
            AuditService auditService,
            TransactionManager txManager,
            Clock clock
    ) {
        this.productDao = productDao;
        this.auditService = auditService;
        this.txManager = txManager;
        this.clock = clock;
    }

    public Product createProduct(
            String sku,
            String name,
            String category,
            BigDecimal price,
            int initialStock,
            int reorderLevel,
            String actor
    ) {
        String cleanSku = InputValidator.normalizeSku(sku);
        String cleanName = InputValidator.normalizeName(name, "Product name", 160);
        String cleanCategory = InputValidator.normalizeName(category, "Category", 80);
        BigDecimal cleanPrice = InputValidator.validateMoney(price, "Price", true);
        int cleanStock = InputValidator.validateNonNegativeInt(initialStock, "Initial stock");
        int cleanReorder = InputValidator.validateNonNegativeInt(reorderLevel, "Reorder level");

        return txManager.inTransaction(() -> {
            Instant now = clock.instant();
            Product created = productDao.insert(cleanSku, cleanName, cleanCategory, cleanPrice, cleanStock, cleanReorder, now);
            auditService.record(actor, "PRODUCT_CREATED", "PRODUCT", String.valueOf(created.id()),
                    "Created SKU " + created.sku() + " (" + created.name() + ") price=" + created.price());
            return created;
        });
    }

    public Product adjustPrice(long productId, BigDecimal newPrice, long expectedVersion, String actor) {
        BigDecimal cleanPrice = InputValidator.validateMoney(newPrice, "New price", true);
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("Expected version must be non-negative");
        }

        return txManager.inTransaction(() -> {
            Product before = productDao.findById(productId)
                    .orElseThrow(() -> new NotFoundException("Product not found: id=" + productId));
            Product updated = productDao.updatePriceWithOptimisticLock(productId, cleanPrice, expectedVersion, clock.instant());
            auditService.record(actor, "PRODUCT_PRICE_ADJUSTED", "PRODUCT", String.valueOf(productId),
                    "SKU " + updated.sku() + " price " + before.price() + " -> " + updated.price()
                            + " (v" + expectedVersion + " -> v" + updated.version() + ")");
            return updated;
        });
    }

    public Product getById(long productId) {
        return productDao.findById(productId)
                .orElseThrow(() -> new NotFoundException("Product not found: id=" + productId));
    }

    public Product getBySku(String sku) {
        String cleanSku = InputValidator.normalizeSku(sku);
        return productDao.findBySku(cleanSku)
                .orElseThrow(() -> new NotFoundException("Product not found for SKU: " + cleanSku));
    }

    public List<Product> listAll() {
        return productDao.findAll();
    }

    public List<Product> listLowStock() {
        return productDao.findLowStock();
    }
}
