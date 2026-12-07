package com.autoparts.erp.auth.service;

import java.util.Optional;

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

    record IssuedRefreshToken(String refreshToken, long expiresInSeconds, java.util.UUID sessionId,
                              java.time.Instant absoluteExpiresAt, java.time.Instant idleExpiresAt) {
    }

    record RotatedTokens(
            String accessToken,
            String refreshToken,
            long expiresInSeconds,
            long refreshExpiresInSeconds,
            String username,
            java.util.UUID sessionId,
            java.time.Instant absoluteExpiresAt,
            java.time.Instant idleExpiresAt
    ) {
    }
}