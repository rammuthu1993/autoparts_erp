package com.autoparts.erp.auth.model;

import java.time.Instant;
import java.util.UUID;

public record RefreshToken(
        Long id, Long userId, String username, String tokenHash, UUID tokenFamily,
        Instant expiresAt, Instant revokedAt, Instant lastActivityAt, Instant absoluteExpiresAt
) {
    /** Backward-compatible constructor for existing unit fixtures. */
    public RefreshToken(Long id, Long userId, String username, String tokenHash, UUID tokenFamily,
                        Instant expiresAt, Instant revokedAt) {
        this(id, userId, username, tokenHash, tokenFamily, expiresAt, revokedAt,
             Instant.now(), expiresAt);
    }
}
