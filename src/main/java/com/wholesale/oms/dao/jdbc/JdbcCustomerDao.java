package com.wholesale.oms.dao.jdbc;

import com.wholesale.oms.dao.CustomerDao;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.model.Customer;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JdbcCustomerDao implements CustomerDao {

    private final JdbcTransactionManager txManager;

    public JdbcCustomerDao(JdbcTransactionManager txManager) {
        this.txManager = txManager;
    }

    @Override
    public Customer insert(String name, String email, String phone, Instant now) {
        String sql = """
                INSERT INTO customers (name, email, phone, active, created_at, updated_at)
                VALUES (?, ?, ?, TRUE, ?, ?)
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, email);
            if (phone == null || phone.isBlank()) {
                ps.setNull(3, Types.VARCHAR);
            } else {
                ps.setString(3, phone);
            }
            JdbcTransactionManager.setInstant(ps, 4, now);
            JdbcTransactionManager.setInstant(ps, 5, now);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("No generated key returned for customer insert");
                }
                long id = keys.getLong(1);
                return new Customer(id, name, email, phone, true, now, now);
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("customer creation", e);
        }
    }

    @Override
    public Customer update(long id, String name, String email, String phone, Instant now) {
        String sql = """
                UPDATE customers
                SET name = ?, email = ?, phone = ?, updated_at = ?
                WHERE id = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setString(1, name);
            ps.setString(2, email);
            if (phone == null || phone.isBlank()) {
                ps.setNull(3, Types.VARCHAR);
            } else {
                ps.setString(3, phone);
            }
            JdbcTransactionManager.setInstant(ps, 4, now);
            ps.setLong(5, id);
            int updated = ps.executeUpdate();
            if (updated == 0) {
                throw new NotFoundException("Customer not found: id=" + id);
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("customer update", e);
        }
        return findById(id).orElseThrow(() -> new NotFoundException("Customer not found: id=" + id));
    }

    @Override
    public Customer deactivate(long id, Instant now) {
        String sql = """
                UPDATE customers
                SET active = FALSE, updated_at = ?
                WHERE id = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            JdbcTransactionManager.setInstant(ps, 1, now);
            ps.setLong(2, id);
            int updated = ps.executeUpdate();
            if (updated == 0) {
                throw new NotFoundException("Customer not found: id=" + id);
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("customer deactivation", e);
        }
        return findById(id).orElseThrow(() -> new NotFoundException("Customer not found: id=" + id));
    }

    @Override
    public Optional<Customer> findById(long id) {
        String sql = """
                SELECT id, name, email, phone, active, created_at, updated_at
                FROM customers
                WHERE id = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("customer lookup", e);
        }
    }

    @Override
    public Optional<Customer> findByEmail(String email) {
        String sql = """
                SELECT id, name, email, phone, active, created_at, updated_at
                FROM customers
                WHERE email = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("customer email lookup", e);
        }
    }

    @Override
    public List<Customer> search(String query) {
        String sql = """
                SELECT id, name, email, phone, active, created_at, updated_at
                FROM customers
                WHERE LOWER(name) LIKE ? OR LOWER(email) LIKE ?
                ORDER BY id ASC
                """;
        String pattern = "%" + escapeLike(query.toLowerCase()) + "%";
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setString(1, pattern);
            ps.setString(2, pattern);
            try (ResultSet rs = ps.executeQuery()) {
                List<Customer> results = new ArrayList<>();
                while (rs.next()) {
                    results.add(mapRow(rs));
                }
                return results;
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("customer search", e);
        }
    }

    @Override
    public List<Customer> findAll() {
        String sql = """
                SELECT id, name, email, phone, active, created_at, updated_at
                FROM customers
                ORDER BY id ASC
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Customer> results = new ArrayList<>();
            while (rs.next()) {
                results.add(mapRow(rs));
            }
            return results;
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("listing customers", e);
        }
    }

    private static Customer mapRow(ResultSet rs) throws SQLException {
        return new Customer(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getBoolean("active"),
                JdbcTransactionManager.getInstant(rs, "created_at"),
                JdbcTransactionManager.getInstant(rs, "updated_at")
        );
    }

    private static String escapeLike(String input) {
        return input.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
