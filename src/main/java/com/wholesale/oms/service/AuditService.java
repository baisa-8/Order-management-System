package com.wholesale.oms.service;

import com.wholesale.oms.dao.AuditLogDao;
import com.wholesale.oms.model.AuditLogEntry;

import java.time.Clock;
import java.util.List;

/**
 * Records and queries immutable audit trail entries.
 */
public class AuditService {

    private final AuditLogDao auditLogDao;
    private final Clock clock;

    public AuditService(AuditLogDao auditLogDao, Clock clock) {
        this.auditLogDao = auditLogDao;
        this.clock = clock;
    }

    public AuditLogEntry record(String actor, String action, String entityType, String entityId, String details) {
        String safeActor = InputValidator.normalizeActor(actor);
        return auditLogDao.insert(safeActor, action, entityType, entityId, details, clock.instant());
    }

    public List<AuditLogEntry> listRecent(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        return auditLogDao.findRecent(safeLimit);
    }

    public List<AuditLogEntry> findByEntity(String entityType, String entityId) {
        return auditLogDao.findByEntity(entityType, entityId);
    }
}
