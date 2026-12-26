package com.autoparts.erp.auth.service;

import java.util.Optional;

import java.time.Instant;
import java.util.UUID;
public interface RefreshTokenService {

    IssuedRefreshToken createRefreshToken(Long userId);

    default IssuedRefreshToken createRefreshToken(Long userId, String userAgent, String ipAddress) {
        return createRefreshToken(userId);
    }

    Optional<RotatedTokens> refresh(String rawToken);

    default Optional<RotatedTokens> refresh(String rawToken, String userAgent, String ipAddress) {
        return refresh(rawToken);
    }

    void revokeRefreshToken(String rawToken);

    void revokeAllForUser(Long userId);

    record IssuedRefreshToken(String refreshToken, long expiresInSeconds, UUID sessionId,
                              Instant absoluteExpiresAt, Instant idleExpiresAt) {
    }

    record RotatedTokens(
            String accessToken,
            String refreshToken,
            long expiresInSeconds,
            long refreshExpiresInSeconds,
            String username,
            UUID sessionId,
            Instant absoluteExpiresAt,
            Instant idleExpiresAt
    ) {
    }
}