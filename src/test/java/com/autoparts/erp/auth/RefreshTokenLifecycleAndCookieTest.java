package com.autoparts.erp.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import com.autoparts.erp.auth.controller.AuthController;
import com.autoparts.erp.auth.dto.LoginRequest;
import com.autoparts.erp.auth.dto.LoginResponse;
import com.autoparts.erp.auth.model.RefreshToken;
import com.autoparts.erp.auth.repository.RefreshTokenRepository;
import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.auth.service.AuthService;
import com.autoparts.erp.auth.service.PasswordRecoveryService;
import com.autoparts.erp.auth.service.RefreshTokenCookieService;
import com.autoparts.erp.auth.service.RefreshTokenService;
import com.autoparts.erp.auth.serviceimpl.RefreshTokenServiceImpl;
import com.autoparts.erp.config.JwtConfig;
import com.autoparts.erp.security.CustomUserDetailsService;
import com.autoparts.erp.security.JwtService;
import com.autoparts.erp.security.ratelimit.ClientIpResolver;

import jakarta.servlet.http.Cookie;

class RefreshTokenLifecycleAndCookieTest {

    private static final String ISSUER = "autoparts-erp";
    private static final String TEST_SECRET = Base64.getEncoder().encodeToString(
            "test-only-secret-with-at-least-32-bytes".getBytes(StandardCharsets.UTF_8));

    private JwtService jwtService() {
        JwtConfig jwtConfig = new JwtConfig();
        SecretKey key = jwtConfig.jwtSecretKey(TEST_SECRET);
        return new JwtService(jwtConfig.jwtEncoder(key), ISSUER, 900);
    }

    @Test
    void validRefreshRotatesTokenAndPreservesFamily() {
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
        CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
        RefreshTokenServiceImpl service = new RefreshTokenServiceImpl(repo, userDetailsService, jwtService(), 604800, 172800, 518400);

        UUID family = UUID.randomUUID();
        RefreshToken existing = new RefreshToken(10L, 1L, "alice", "hash", family, Instant.now().plusSeconds(3600), null);
        when(repo.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(existing));
        when(repo.revokeAndReplace(eq(10L), any(Instant.class), anyString())).thenReturn(1);
        when(userDetailsService.loadUserByUsername("alice"))
                .thenReturn(new User("alice", "hash", true, true, true, true,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        Optional<RefreshTokenService.RotatedTokens> rotated = service.refresh("raw-token-value", "Chrome", "127.0.0.1");

        assertTrue(rotated.isPresent());
        assertNotEquals("raw-token-value", rotated.get().refreshToken());
        assertEquals("alice", rotated.get().username());
        verify(repo).revokeAndReplace(eq(10L), any(Instant.class), anyString());
        verify(repo).insertSession(eq(1L), anyString(), eq(family), any(Instant.class), any(Instant.class), any(Instant.class), eq("Chrome"), eq("127.0.0.1"));
    }

    @Test
    void reusedRevokedTokenRevokesEntireFamily() {
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
        CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
        RefreshTokenServiceImpl service = new RefreshTokenServiceImpl(repo, userDetailsService, jwtService(), 604800, 172800, 518400);

        UUID family = UUID.randomUUID();
        RefreshToken revoked = new RefreshToken(10L, 1L, "alice", "hash", family,
                Instant.now().plusSeconds(3600), Instant.now().minusSeconds(60));
        when(repo.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(revoked));

        Optional<RefreshTokenService.RotatedTokens> rotated = service.refresh("reused-token");

        assertTrue(rotated.isEmpty());
        verify(repo).revokeTokenFamily(eq(family), any(Instant.class));
    }

    @Test
    void expiredRefreshTokenRevokesFamilyAndFails() {
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
        CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
        RefreshTokenServiceImpl service = new RefreshTokenServiceImpl(repo, userDetailsService, jwtService(), 604800, 172800, 518400);

        UUID family = UUID.randomUUID();
        RefreshToken expired = new RefreshToken(10L, 1L, "alice", "hash", family,
                Instant.now().minusSeconds(10), null);
        when(repo.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(expired));

        Optional<RefreshTokenService.RotatedTokens> rotated = service.refresh("expired-token");

        assertTrue(rotated.isEmpty());
        verify(repo).revokeTokenFamily(eq(family), any(Instant.class));
    }

    @Test
    void sessionPastAbsoluteExpiryIsRejectedAndFamilyRevoked() {
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
        CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
        RefreshTokenServiceImpl service = new RefreshTokenServiceImpl(repo, userDetailsService, jwtService(), 604800, 172800, 518400);
        UUID family = UUID.randomUUID();
        RefreshToken expired = new RefreshToken(10L, 1L, "alice", "hash", family,
                Instant.now().plusSeconds(3600), null, Instant.now(), Instant.now().minusSeconds(1));
        when(repo.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(expired));

        Optional<RefreshTokenService.RotatedTokens> rotated = service.refresh("absolute-expired-token");

        assertTrue(rotated.isEmpty());
        verify(repo).revokeTokenFamily(eq(family), any(Instant.class));
    }

    @Test
    void sessionPastIdleDeadlineIsRejectedAndFamilyRevoked() {
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
        CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
        RefreshTokenServiceImpl service = new RefreshTokenServiceImpl(repo, userDetailsService, jwtService(), 604800, 172800, 518400);
        UUID family = UUID.randomUUID();
        RefreshToken idle = new RefreshToken(10L, 1L, "alice", "hash", family,
                Instant.now().plusSeconds(3600), null, Instant.now().minusSeconds(172801), Instant.now().plusSeconds(3600));
        when(repo.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(idle));

        Optional<RefreshTokenService.RotatedTokens> rotated = service.refresh("idle-expired-token");

        assertTrue(rotated.isEmpty());
        verify(repo).revokeTokenFamily(eq(family), any(Instant.class));
    }

    @Test
    void disabledUserAccountRevokesFamilyOnRefresh() {
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
        CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
        RefreshTokenServiceImpl service = new RefreshTokenServiceImpl(repo, userDetailsService, jwtService(), 604800, 172800, 518400);

        UUID family = UUID.randomUUID();
        RefreshToken active = new RefreshToken(10L, 1L, "alice", "hash", family,
                Instant.now().plusSeconds(3600), null);
        when(repo.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(active));
        when(userDetailsService.loadUserByUsername("alice"))
                .thenReturn(new User("alice", "hash", false, true, true, true, List.of()));

        Optional<RefreshTokenService.RotatedTokens> rotated = service.refresh("active-token");

        assertTrue(rotated.isEmpty());
        verify(repo).revokeTokenFamily(eq(family), any(Instant.class));
    }

    @Test
    void concurrentRefreshLossReturnsEmptyWithoutInsertingDuplicate() {
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
        CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
        RefreshTokenServiceImpl service = new RefreshTokenServiceImpl(repo, userDetailsService, jwtService(), 604800, 172800, 518400);

        UUID family = UUID.randomUUID();
        RefreshToken active = new RefreshToken(10L, 1L, "alice", "hash", family,
                Instant.now().plusSeconds(3600), null);
        when(repo.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(active));
        when(userDetailsService.loadUserByUsername("alice"))
                .thenReturn(new User("alice", "hash", true, true, true, true, List.of()));
        when(repo.revokeAndReplace(anyLong(), any(Instant.class), anyString())).thenReturn(0);

        Optional<RefreshTokenService.RotatedTokens> rotated = service.refresh("raced-token");

        assertTrue(rotated.isEmpty());
    }

    @Test
    void cookieServiceSetsSecureHttpOnlyAttributesAndBlocksCrossOriginCsrf() {
        RefreshTokenCookieService cookieService = new RefreshTokenCookieService(
                "autoparts_refresh_token", true, "Strict", "/api/v1/auth", "http://localhost:4200");

        String header = cookieService.buildRefreshTokenCookie("secret-raw", 604800).toString();
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("Secure"));
        assertTrue(header.contains("SameSite=Strict"));
        assertTrue(header.contains("Path=/api/v1/auth"));

        MockHttpServletRequest evilOriginReq = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
        evilOriginReq.addHeader("Origin", "https://evil.example.com");
        assertThrows(AccessDeniedException.class, () -> cookieService.validateCookieRequestOrigin(evilOriginReq));

        MockHttpServletRequest validOriginReq = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
        validOriginReq.addHeader("Origin", "http://localhost:4200");
        cookieService.validateCookieRequestOrigin(validOriginReq);
    }

    @Test
    void authControllerSetsAndClearsHttpOnlyRefreshCookieWithoutExposingTokenInJson() {
        AuthService authService = mock(AuthService.class);
        RefreshTokenService refreshService = mock(RefreshTokenService.class);
        RefreshTokenCookieService cookieService = new RefreshTokenCookieService(
                "autoparts_refresh_token", false, "Lax", "/api/v1/auth", "http://localhost:4200");
        AuthController controller = new AuthController(
                authService,
                refreshService,
                cookieService,
                mock(PasswordRecoveryService.class),
                mock(CurrentUserService.class),
                new ClientIpResolver(false, "127.0.0.1")
        );

        when(authService.login(any(), any(), any()))
                .thenReturn(new LoginResponse("jwt-1", "refresh-1", "Bearer", 900, 604800, "alice"));

        MockHttpServletRequest loginReq = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        var loginResp = controller.login(new LoginRequest("alice", "pw"), loginReq);
        assertNull(loginResp.getBody().refreshToken());
        assertTrue(loginResp.getHeaders().getFirst(HttpHeaders.SET_COOKIE).contains("autoparts_refresh_token=refresh-1"));

        Instant now = Instant.now();
        when(refreshService.refresh(eq("refresh-1"), any(), any()))
                .thenReturn(Optional.of(new RefreshTokenService.RotatedTokens(
                        "jwt-2",
                        "refresh-2",
                        900,
                        604800,
                        "alice",
                        UUID.randomUUID(),
                        now.plusSeconds(604800),
                        now.plusSeconds(172800))));

        MockHttpServletRequest refreshReq = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
        refreshReq.addHeader("Origin", "http://localhost:4200");
        refreshReq.setCookies(new Cookie("autoparts_refresh_token", "refresh-1"));
        var refreshResp = controller.refresh(null, refreshReq);
        assertEquals(HttpStatus.OK, refreshResp.getStatusCode());
        assertEquals("jwt-2", refreshResp.getBody().accessToken());
        assertNull(refreshResp.getBody().refreshToken());
        assertTrue(refreshResp.getHeaders().getFirst(HttpHeaders.SET_COOKIE).contains("autoparts_refresh_token=refresh-2"));

        MockHttpServletRequest logoutReq = new MockHttpServletRequest("POST", "/api/v1/auth/logout");
        logoutReq.addHeader("Origin", "http://localhost:4200");
        logoutReq.setCookies(new Cookie("autoparts_refresh_token", "refresh-2"));
        var logoutResp = controller.logout(null, logoutReq);
        assertEquals(HttpStatus.NO_CONTENT, logoutResp.getStatusCode());
        assertFalse(logoutResp.getHeaders().getFirst(HttpHeaders.SET_COOKIE).contains("refresh-2"));
        assertTrue(logoutResp.getHeaders().getFirst(HttpHeaders.SET_COOKIE).contains("Max-Age=0"));
        verify(refreshService).revokeRefreshToken("refresh-2");
    }
}
