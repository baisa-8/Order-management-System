package com.wholesale.oms.model;

import java.time.Instant;

/**
 * Immutable audit trail record capturing who performed what action and when.
 */
public record AuditLogEntry(
        Long id,
        String actor,
        String action,
        String entityType,
        String entityId,
        String details,
        Instant occurredAt
) {
}
