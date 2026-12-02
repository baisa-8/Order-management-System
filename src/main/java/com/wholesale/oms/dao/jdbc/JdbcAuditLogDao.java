package com.wholesale.oms.dao.jdbc;

import com.wholesale.oms.dao.AuditLogDao;
import com.wholesale.oms.model.AuditLogEntry;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class JdbcAuditLogDao implements AuditLogDao {

    private final JdbcTransactionManager txManager;

    public JdbcAuditLogDao(JdbcTransactionManager txManager) {
        this.txManager = txManager;
    }

    @Override
    public AuditLogEntry insert(
            String actor,
            String action,
            String entityType,
            String entityId,
            String details,
            Instant occurredAt
    ) {
        String sql = """
                INSERT INTO audit_logs (actor, action, entity_type, entity_id, details, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        String safeDetails = details == null ? "" : (details.length() > 500 ? details.substring(0, 500) : details);
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, actor);
            ps.setString(2, action);
            ps.setString(3, entityType);
            ps.setString(4, entityId);
            ps.setString(5, safeDetails);
            JdbcTransactionManager.setInstant(ps, 6, occurredAt);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                Long id = keys.next() ? keys.getLong(1) : null;
                return new AuditLogEntry(id, actor, action, entityType, entityId, safeDetails, occurredAt);
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("writing audit log", e);
        }
    }

    @Override
    public List<AuditLogEntry> findRecent(int limit) {
        String sql = """
                SELECT id, actor, action, entity_type, entity_id, details, occurred_at
                FROM audit_logs
                ORDER BY occurred_at DESC, id DESC
                LIMIT ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                List<AuditLogEntry> entries = new ArrayList<>();
                while (rs.next()) {
                    entries.add(mapRow(rs));
                }
                return entries;
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("reading audit logs", e);
        }
    }

    @Override
    public List<AuditLogEntry> findByEntity(String entityType, String entityId) {
        String sql = """
                SELECT id, actor, action, entity_type, entity_id, details, occurred_at
                FROM audit_logs
                WHERE entity_type = ? AND entity_id = ?
                ORDER BY occurred_at DESC, id DESC
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setString(1, entityType);
            ps.setString(2, entityId);
            try (ResultSet rs = ps.executeQuery()) {
                List<AuditLogEntry> entries = new ArrayList<>();
                while (rs.next()) {
                    entries.add(mapRow(rs));
                }
                return entries;
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("filtering audit logs", e);
        }
    }

    private static AuditLogEntry mapRow(ResultSet rs) throws SQLException {
        return new AuditLogEntry(
                rs.getLong("id"),
                rs.getString("actor"),
                rs.getString("action"),
                rs.getString("entity_type"),
                rs.getString("entity_id"),
                rs.getString("details"),
                JdbcTransactionManager.getInstant(rs, "occurred_at")
        );
    }
}
