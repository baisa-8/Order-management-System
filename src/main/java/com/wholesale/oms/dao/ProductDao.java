package com.wholesale.oms.dao;

import com.wholesale.oms.model.Product;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ProductDao {

    Product insert(String sku, String name, String category, BigDecimal price, int stockQty, int reorderLevel, Instant now);

    Optional<Product> findById(long id);

    Optional<Product> findBySku(String sku);

    List<Product> findAll();

    List<Product> findLowStock();

    Product updatePriceWithOptimisticLock(long id, BigDecimal newPrice, long expectedVersion, Instant now);

    void decrementStock(long productId, int quantity, Instant now);

    void incrementStock(long productId, int quantity, Instant now);
}
