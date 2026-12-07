package com.autoparts.erp.auth.dto;

import java.time.Instant;

public record LoginResponse(
        String accessToken, String refreshToken, String tokenType, long expiresInSeconds,
        long refreshExpiresInSeconds, String username, Instant absoluteExpiresAt, Instant idleExpiresAt
) {
    public LoginResponse(String accessToken, String refreshToken, String tokenType, long expiresInSeconds,
                         long refreshExpiresInSeconds, String username) {
        this(accessToken, refreshToken, tokenType, expiresInSeconds, refreshExpiresInSeconds, username, null, null);
    }
}
