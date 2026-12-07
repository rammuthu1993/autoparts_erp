package com.autoparts.erp.security;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.autoparts.erp.auth.repository.RefreshTokenRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Enforces database-backed idle and absolute session expiry for every authenticated API request. */
@Component
public class SessionPolicyFilter extends OncePerRequestFilter {
    public static final String USER_ACTIVITY_HEADER = "X-ERP-User-Activity";
    private final RefreshTokenRepository repository;
    private final Duration idleTimeout;

    public SessionPolicyFilter(RefreshTokenRepository repository,
            @Value("${app.security.session.idle-timeout-seconds:172800}") long idleTimeoutSeconds) {
        this.repository = repository;
        this.idleTimeout = Duration.ofSeconds(idleTimeoutSeconds);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)) {
            chain.doFilter(request, response);
            return;
        }

        String sessionClaim = jwtAuth.getToken().getClaimAsString("sid");
        UUID sessionId;
        try { sessionId = UUID.fromString(sessionClaim); }
        catch (Exception invalidSession) {
            reject(response); return;
        }

        Instant now = Instant.now();
        Instant idleCutoff = now.minus(idleTimeout);
        if ("true".equalsIgnoreCase(request.getHeader(USER_ACTIVITY_HEADER))) {
            repository.recordUserActivity(sessionId, now, idleCutoff);
        }
        if (!repository.isSessionActive(sessionId, now, idleCutoff)) {
            repository.revokeTokenFamily(sessionId, now);
            reject(response);
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType("application/json");
        response.getWriter().write("{\"code\":\"SESSION_EXPIRED\",\"message\":\"Your session has expired. Please sign in again.\"}");
    }
}
