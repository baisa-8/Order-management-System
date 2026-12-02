package com.wholesale.oms.dao.jdbc;

import com.wholesale.oms.dao.OrderDao;
import com.wholesale.oms.exception.InvalidStatusTransitionException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLine;
import com.wholesale.oms.model.OrderStatus;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class JdbcOrderDao implements OrderDao {

    private final JdbcTransactionManager txManager;

    public JdbcOrderDao(JdbcTransactionManager txManager) {
        this.txManager = txManager;
    }

    @Override
    public Order insertOrder(long customerId, OrderStatus status, BigDecimal totalAmount, List<OrderLine> lines, Instant now) {
        String insertOrderSql = """
                INSERT INTO orders (customer_id, status, total_amount, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?)
                """;
        String insertLineSql = """
                INSERT INTO order_lines (order_id, product_id, quantity, unit_price, line_total)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (var ch = txManager.acquireConnection()) {
            long orderId;
            try (PreparedStatement ps = ch.connection().prepareStatement(insertOrderSql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, customerId);
                ps.setString(2, status.name());
                ps.setBigDecimal(3, totalAmount);
                JdbcTransactionManager.setInstant(ps, 4, now);
                JdbcTransactionManager.setInstant(ps, 5, now);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("No generated key returned for order insert");
                    }
                    orderId = keys.getLong(1);
                }
            }

            try (PreparedStatement linePs = ch.connection().prepareStatement(insertLineSql, Statement.RETURN_GENERATED_KEYS)) {
                for (OrderLine line : lines) {
                    linePs.setLong(1, orderId);
                    linePs.setLong(2, line.productId());
                    linePs.setInt(3, line.quantity());
                    linePs.setBigDecimal(4, line.unitPrice());
                    linePs.setBigDecimal(5, line.lineTotal());
                    linePs.addBatch();
                }
                linePs.executeBatch();
            }

            return findById(orderId).orElseThrow(() -> new NotFoundException("Order not found after insert: id=" + orderId));
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("order creation", e);
        }
    }

    @Override
    public Optional<Order> findById(long id) {
        return findByIdInternal(id, false);
    }

    @Override
    public Optional<Order> findByIdForUpdate(long id) {
        return findByIdInternal(id, true);
    }

    private Optional<Order> findByIdInternal(long id, boolean forUpdate) {
        String orderSql = """
                SELECT o.id, o.customer_id, c.name AS customer_name, o.status, o.total_amount, o.created_at, o.updated_at
                FROM orders o
                JOIN customers c ON c.id = o.customer_id
                WHERE o.id = ?
                """ + (forUpdate ? " FOR UPDATE" : "");
        String linesSql = """
                SELECT ol.id, ol.order_id, ol.product_id, p.sku, p.name AS product_name, p.category,
                       ol.quantity, ol.unit_price, ol.line_total
                FROM order_lines ol
                JOIN products p ON p.id = ol.product_id
                WHERE ol.order_id = ?
                ORDER BY ol.id ASC
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement orderPs = ch.connection().prepareStatement(orderSql)) {
            orderPs.setLong(1, id);
            try (ResultSet rs = orderPs.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                List<OrderLine> lines = new ArrayList<>();
                try (PreparedStatement linesPs = ch.connection().prepareStatement(linesSql)) {
                    linesPs.setLong(1, id);
                    try (ResultSet lrs = linesPs.executeQuery()) {
                        while (lrs.next()) {
                            lines.add(mapLine(lrs));
                        }
                    }
                }
                return Optional.of(mapOrder(rs, lines));
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("order lookup", e);
        }
    }

    @Override
    public List<Order> findAll() {
        String ordersSql = """
                SELECT o.id, o.customer_id, c.name AS customer_name, o.status, o.total_amount, o.created_at, o.updated_at
                FROM orders o
                JOIN customers c ON c.id = o.customer_id
                ORDER BY o.id ASC
                """;
        String linesSql = """
                SELECT ol.id, ol.order_id, ol.product_id, p.sku, p.name AS product_name, p.category,
                       ol.quantity, ol.unit_price, ol.line_total
                FROM order_lines ol
                JOIN products p ON p.id = ol.product_id
                ORDER BY ol.order_id ASC, ol.id ASC
                """;
        try (var ch = txManager.acquireConnection()) {
            Map<Long, List<OrderLine>> linesByOrder = new LinkedHashMap<>();
            try (PreparedStatement linesPs = ch.connection().prepareStatement(linesSql);
                 ResultSet lrs = linesPs.executeQuery()) {
                while (lrs.next()) {
                    OrderLine line = mapLine(lrs);
                    linesByOrder.computeIfAbsent(line.orderId(), k -> new ArrayList<>()).add(line);
                }
            }

            List<Order> orders = new ArrayList<>();
            try (PreparedStatement ordersPs = ch.connection().prepareStatement(ordersSql);
                 ResultSet ors = ordersPs.executeQuery()) {
                while (ors.next()) {
                    long orderId = ors.getLong("id");
                    orders.add(mapOrder(ors, linesByOrder.getOrDefault(orderId, List.of())));
                }
            }
            return orders;
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("listing orders", e);
        }
    }

    @Override
    public void updateStatus(long orderId, OrderStatus expectedCurrent, OrderStatus nextStatus, Instant now) {
        String sql = """
                UPDATE orders
                SET status = ?, updated_at = ?
                WHERE id = ? AND status = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setString(1, nextStatus.name());
            JdbcTransactionManager.setInstant(ps, 2, now);
            ps.setLong(3, orderId);
            ps.setString(4, expectedCurrent.name());
            int updated = ps.executeUpdate();
            if (updated == 0) {
                Order existing = findById(orderId)
                        .orElseThrow(() -> new NotFoundException("Order not found: id=" + orderId));
                throw new InvalidStatusTransitionException(
                        "Cannot transition order id=" + orderId + " from " + existing.status() + " to " + nextStatus);
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("order status update", e);
        }
    }

    private static Order mapOrder(ResultSet rs, List<OrderLine> lines) throws SQLException {
        return new Order(
                rs.getLong("id"),
                rs.getLong("customer_id"),
                rs.getString("customer_name"),
                OrderStatus.valueOf(rs.getString("status")),
                rs.getBigDecimal("total_amount"),
                JdbcTransactionManager.getInstant(rs, "created_at"),
                JdbcTransactionManager.getInstant(rs, "updated_at"),
                lines
        );
    }

    private static OrderLine mapLine(ResultSet rs) throws SQLException {
        return new OrderLine(
                rs.getLong("id"),
                rs.getLong("order_id"),
                rs.getLong("product_id"),
                rs.getString("sku"),
                rs.getString("product_name"),
                rs.getString("category"),
                rs.getInt("quantity"),
                rs.getBigDecimal("unit_price"),
                rs.getBigDecimal("line_total")
        );
    }
}
