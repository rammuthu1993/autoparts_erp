package com.autoparts.erp.auth.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record UserResponse(
        UUID uuid,
        String username,
        String email,
        boolean emailVerified,
        boolean enabled,
        int failedLoginAttempts,
        Instant lockedUntil,
        boolean locked,
        Set<String> roles,
        Instant createdAt,
        Instant updatedAt
) {}
