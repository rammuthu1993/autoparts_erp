package com.autoparts.erp.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
public final class TestSessionTokenHelper {

    private TestSessionTokenHelper() {
    }

    public static String createBearerToken(
            JwtEncoder jwtEncoder,
            JdbcTemplate jdbcTemplate,
            String issuer,
            String username,
            List<String> roles,
            Long userId
    ) {
        Long effectiveUserId = ensureUserExists(jdbcTemplate, userId, username);
        UUID sessionId = UUID.randomUUID();
        Instant now = Instant.now();
        Instant refreshExpiry = now.plusSeconds(86400);

        String hex32 = sessionId.toString().replace("-", "");
        String tokenHash64 = hex32 + hex32;

        jdbcTemplate.update(
                """
                INSERT INTO refresh_tokens (
                    user_id, token_hash, token_family, expires_at,
                    last_activity_at, absolute_expires_at, user_agent, ip_address
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                effectiveUserId,
                tokenHash64,
                sessionId,
                Timestamp.from(refreshExpiry),
                Timestamp.from(now),
                Timestamp.from(refreshExpiry),
                "JUnit-MockMvc",
                "127.0.0.1"
        );

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .subject(username)
                .claim("roles", roles)
                .claim("user_id", effectiveUserId)
                .claim("sid", sessionId.toString())
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public static void authenticateAsAdmin(JdbcTemplate jdbcTemplate) {
        List<String> admins = jdbcTemplate.queryForList(
                """
                SELECT u.username
                FROM users u
                JOIN user_roles ur ON ur.user_id = u.id
                JOIN roles r ON r.id = ur.role_id
                WHERE u.enabled = TRUE AND r.name = 'ADMIN'
                ORDER BY u.id ASC
                LIMIT 1
                """,
                String.class
        );
        String adminUsername;
        if (!admins.isEmpty()) {
            adminUsername = admins.get(0);
        } else {
            adminUsername = "test_admin_" + UUID.randomUUID().toString().substring(0, 6);
            Long adminId = jdbcTemplate.queryForObject(
                    "INSERT INTO users (uuid, username, password_hash, enabled) VALUES (?, ?, ?, true) RETURNING id",
                    Long.class,
                    UUID.randomUUID(),
                    adminUsername,
                    "$2a$10$dummyhashfortestsonly0000000000000000000000000000000"
            );
            jdbcTemplate.update(
                    "INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE name = 'ADMIN' ON CONFLICT DO NOTHING",
                    adminId
            );
        }
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        adminUsername,
                        "N/A",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                )
        );
    }

    private static Long ensureUserExists(JdbcTemplate jdbcTemplate, Long userId, String username) {
        if (userId != null) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE id = ?",
                    Integer.class,
                    userId
            );
            if (count != null && count > 0) {
                return userId;
            }
        }
        String prefix = (username != null && !username.isBlank()) ? username : "test_user";
        String safeUsername = prefix + "_" + UUID.randomUUID().toString().substring(0, 6);
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (uuid, username, password_hash, enabled) VALUES (?, ?, ?, true) RETURNING id",
                Long.class,
                UUID.randomUUID(),
                safeUsername,
                "$2a$10$dummyhashfortestsonly0000000000000000000000000000000"
        );
    }
}
