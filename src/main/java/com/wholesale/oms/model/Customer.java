package com.wholesale.oms.model;

import java.time.Instant;

/**
 * Wholesale customer account.
 */
public record Customer(
        Long id,
        String name,
        String email,
        String phone,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
