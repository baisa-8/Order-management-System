package com.wholesale.oms.dao;

import com.wholesale.oms.model.AuditLogEntry;

import java.time.Instant;
import java.util.List;

public interface AuditLogDao {

    AuditLogEntry insert(String actor, String action, String entityType, String entityId, String details, Instant occurredAt);

    List<AuditLogEntry> findRecent(int limit);

    List<AuditLogEntry> findByEntity(String entityType, String entityId);
}
