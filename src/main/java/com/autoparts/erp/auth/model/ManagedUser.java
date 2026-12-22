package com.autoparts.erp.auth.model;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record ManagedUser(
        Long id,
        UUID uuid,
        String username,
        String email,
        boolean emailVerified,
        boolean enabled,
        int failedLoginAttempts,
        Instant lockedUntil,
        Set<String> roles,
        Instant createdAt,
        Instant updatedAt
) {

    public boolean isLocked() {
        return lockedUntil != null && lockedUntil.isAfter(Instant.now());
    }
}
