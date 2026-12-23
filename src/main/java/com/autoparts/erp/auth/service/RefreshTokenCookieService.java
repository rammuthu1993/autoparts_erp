package com.autoparts.erp.auth.service;

import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

@Service
public class RefreshTokenCookieService {

    private final String cookieName;
    private final boolean cookieSecure;
    private final String sameSite;
    private final String cookiePath;
    private final Set<String> allowedOrigins;
    private final Set<Pattern> allowedOriginPatterns;

    public RefreshTokenCookieService(
            @Value("${app.security.refresh-token.cookie-name:autoparts_refresh_token}") String cookieName,
            @Value("${app.security.refresh-token.cookie-secure:false}") boolean cookieSecure,
            @Value("${app.security.refresh-token.cookie-same-site:Lax}") String sameSite,
            @Value("${app.security.refresh-token.cookie-path:/api/v1/auth}") String cookiePath,
            @Value("${app.security.cors.allowed-origins:http://localhost:4200,http://127.0.0.1:4200,http://localhost:4300,http://127.0.0.1:4300,http://localhost:5173,http://127.0.0.1:5173}") String allowedOrigins
    ) {
        this.cookieName = cookieName;
        this.cookieSecure = cookieSecure;
        this.sameSite = sameSite;
        this.cookiePath = cookiePath;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isBlank() && !origin.contains("*"))
                .collect(Collectors.toUnmodifiableSet());
        this.allowedOriginPatterns = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isBlank() && origin.contains("*"))
                .map(RefreshTokenCookieService::compileOriginPattern)
                .collect(Collectors.toUnmodifiableSet());
    }

    public ResponseCookie buildRefreshTokenCookie(String rawToken, long maxAgeSeconds) {
        return ResponseCookie.from(cookieName, rawToken)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(sameSite)
                .path(cookiePath)
                .maxAge(Duration.ofSeconds(Math.max(0, maxAgeSeconds)))
                .build();
    }

    public ResponseCookie clearRefreshTokenCookie() {
        return ResponseCookie.from(cookieName, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(sameSite)
                .path(cookiePath)
                .maxAge(Duration.ZERO)
                .build();
    }

    public Optional<String> extractRefreshToken(HttpServletRequest request) {
        if (request == null || request.getCookies() == null) {
            return Optional.empty();
        }
        for (Cookie cookie : request.getCookies()) {
            if (cookieName.equals(cookie.getName())
                    && cookie.getValue() != null
                    && !cookie.getValue().isBlank()) {
                return Optional.of(cookie.getValue());
            }
        }
        return Optional.empty();
    }

    /**
     * Guards cookie-authenticated endpoints (/refresh, /logout) against cross-site request forgery
     * when a browser Origin or Referer header is present.
     */
    public void validateCookieRequestOrigin(HttpServletRequest request) {
        if (request == null) {
            return;
        }
        String origin = request.getHeader("Origin");
        if (origin != null && !origin.isBlank()) {
            if (!isAllowedOrigin(origin.trim(), request)) {
                throw new AccessDeniedException("Cross-origin cookie request is not permitted.");
            }
            return;
        }
        String referer = request.getHeader("Referer");
        if (referer != null && !referer.isBlank()) {
            String refererOrigin = extractOrigin(referer.trim());
            if (refererOrigin == null || !isAllowedOrigin(refererOrigin, request)) {
                throw new AccessDeniedException("Cross-origin cookie request is not permitted.");
            }
        }
    }

    private boolean isAllowedOrigin(String origin, HttpServletRequest request) {
        if (allowedOrigins.contains(origin)
                || allowedOriginPatterns.stream().anyMatch(pattern -> pattern.matcher(origin).matches())) {
            return true;
        }
        String requestOrigin = request.getScheme() + "://" + request.getServerName()
                + ((request.getServerPort() == 80 || request.getServerPort() == 443)
                ? ""
                : ":" + request.getServerPort());
        return requestOrigin.equalsIgnoreCase(origin);
    }

    private static Pattern compileOriginPattern(String originPattern) {
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < originPattern.length(); i++) {
            char ch = originPattern.charAt(i);
            if (ch == '*') {
                regex.append(".*");
            } else {
                regex.append(Pattern.quote(String.valueOf(ch)));
            }
        }
        regex.append("$");
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE);
    }

    private String extractOrigin(String url) {
        try {
            URI uri = URI.create(url);
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            int port = uri.getPort();
            return port > 0
                    ? uri.getScheme() + "://" + uri.getHost() + ":" + port
                    : uri.getScheme() + "://" + uri.getHost();
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
