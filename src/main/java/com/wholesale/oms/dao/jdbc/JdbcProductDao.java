package com.wholesale.oms.dao.jdbc;

import com.wholesale.oms.dao.ProductDao;
import com.wholesale.oms.exception.ConcurrentUpdateException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.OutOfStockException;
import com.wholesale.oms.model.Product;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JdbcProductDao implements ProductDao {

    private final JdbcTransactionManager txManager;

    public JdbcProductDao(JdbcTransactionManager txManager) {
        this.txManager = txManager;
    }

    @Override
    public Product insert(
            String sku,
            String name,
            String category,
            BigDecimal price,
            int stockQty,
            int reorderLevel,
            Instant now
    ) {
        String sql = """
                INSERT INTO products (sku, name, category, price, stock_qty, reorder_level, version, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?)
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, sku);
            ps.setString(2, name);
            ps.setString(3, category);
            ps.setBigDecimal(4, price);
            ps.setInt(5, stockQty);
            ps.setInt(6, reorderLevel);
            JdbcTransactionManager.setInstant(ps, 7, now);
            JdbcTransactionManager.setInstant(ps, 8, now);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("No generated key returned for product insert");
                }
                long id = keys.getLong(1);
                return new Product(id, sku, name, category, price, stockQty, reorderLevel, 0L, now, now);
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("product creation", e);
        }
    }

    @Override
    public Optional<Product> findById(long id) {
        String sql = """
                SELECT id, sku, name, category, price, stock_qty, reorder_level, version, created_at, updated_at
                FROM products
                WHERE id = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("product lookup", e);
        }
    }

    @Override
    public Optional<Product> findBySku(String sku) {
        String sql = """
                SELECT id, sku, name, category, price, stock_qty, reorder_level, version, created_at, updated_at
                FROM products
                WHERE sku = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setString(1, sku);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("product SKU lookup", e);
        }
    }

    @Override
    public List<Product> findAll() {
        String sql = """
                SELECT id, sku, name, category, price, stock_qty, reorder_level, version, created_at, updated_at
                FROM products
                ORDER BY id ASC
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Product> results = new ArrayList<>();
            while (rs.next()) {
                results.add(mapRow(rs));
            }
            return results;
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("listing products", e);
        }
    }

    @Override
    public List<Product> findLowStock() {
        String sql = """
                SELECT id, sku, name, category, price, stock_qty, reorder_level, version, created_at, updated_at
                FROM products
                WHERE stock_qty <= reorder_level
                ORDER BY stock_qty ASC, sku ASC
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Product> results = new ArrayList<>();
            while (rs.next()) {
                results.add(mapRow(rs));
            }
            return results;
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("listing low-stock products", e);
        }
    }

    @Override
    public Product updatePriceWithOptimisticLock(long id, BigDecimal newPrice, long expectedVersion, Instant now) {
        String sql = """
                UPDATE products
                SET price = ?, version = version + 1, updated_at = ?
                WHERE id = ? AND version = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setBigDecimal(1, newPrice);
            JdbcTransactionManager.setInstant(ps, 2, now);
            ps.setLong(3, id);
            ps.setLong(4, expectedVersion);
            int updated = ps.executeUpdate();
            if (updated == 0) {
                Optional<Product> existing = findById(id);
                if (existing.isEmpty()) {
                    throw new NotFoundException("Product not found: id=" + id);
                }
                throw new ConcurrentUpdateException(
                        "Product id=" + id + " was modified concurrently (expected version " + expectedVersion
                                + ", current version " + existing.get().version() + ")");
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("product price update", e);
        }
        return findById(id).orElseThrow(() -> new NotFoundException("Product not found: id=" + id));
    }

    @Override
    public void decrementStock(long productId, int quantity, Instant now) {
        String sql = """
                UPDATE products
                SET stock_qty = stock_qty - ?, version = version + 1, updated_at = ?
                WHERE id = ? AND stock_qty >= ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setInt(1, quantity);
            JdbcTransactionManager.setInstant(ps, 2, now);
            ps.setLong(3, productId);
            ps.setInt(4, quantity);
            int updated = ps.executeUpdate();
            if (updated == 0) {
                Product existing = findById(productId)
                        .orElseThrow(() -> new NotFoundException("Product not found: id=" + productId));
                throw new OutOfStockException("Insufficient stock for SKU " + existing.sku()
                        + ": requested " + quantity + ", available " + existing.stockQty());
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("stock decrement", e);
        }
    }

    @Override
    public void incrementStock(long productId, int quantity, Instant now) {
        String sql = """
                UPDATE products
                SET stock_qty = stock_qty + ?, version = version + 1, updated_at = ?
                WHERE id = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setInt(1, quantity);
            JdbcTransactionManager.setInstant(ps, 2, now);
            ps.setLong(3, productId);
            int updated = ps.executeUpdate();
            if (updated == 0) {
                throw new NotFoundException("Product not found: id=" + productId);
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("stock increment", e);
        }
    }

    private static Product mapRow(ResultSet rs) throws SQLException {
        return new Product(
                rs.getLong("id"),
                rs.getString("sku"),
                rs.getString("name"),
                rs.getString("category"),
                rs.getBigDecimal("price"),
                rs.getInt("stock_qty"),
                rs.getInt("reorder_level"),
                rs.getLong("version"),
                JdbcTransactionManager.getInstant(rs, "created_at"),
                JdbcTransactionManager.getInstant(rs, "updated_at")
        );
    }
}
