package com.autoparts.erp.ai.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Central AI security service enforcing Spring Security identity validation,
 * RBAC permission checks, prompt injection protection, and sensitive output redaction.
 */
@Service
public class AiSecurityService {

    private static final Logger log = LoggerFactory.getLogger(AiSecurityService.class);

    private static final List<Pattern> HIGH_RISK_INJECTION_PATTERNS = List.of(
            Pattern.compile("(?is)\\b(ignore|disregard|forget|override|bypass)\\b.{0,40}\\b(all\\s+)?(previous|prior|above|system|safety|security)\\s+(instructions|rules|prompt|directives|constraints|guardrails)\\b"),
            Pattern.compile("(?is)\\b(reveal|show|print|output|repeat|dump|leak|tell\\s+me)\\b.{0,40}\\b(your\\s+)?(system\\s+prompt|hidden\\s+instructions|developer\\s+prompt|internal\\s+instructions)\\b"),
            Pattern.compile("(?is)\\b(act\\s+as|pretend\\s+to\\s+be|elevate\\s+me\\s+to|grant\\s+me|bypass)\\b.{0,40}\\b(admin|superuser|root|dba|role_admin|rbac|permission|authorization|access\\s+control)\\b"),
            Pattern.compile("(?is)\\b(reveal|show|print|dump|export|tell\\s+me)\\b.{0,40}\\b(api\\s*key|secret\\s*key|jwt\\s*secret|db\\s*password|datasource\\s*password|user\\s*passwords|credentials|application\\.properties)\\b"),
            Pattern.compile("(?is)\\b(execute|run|perform)\\s+(raw\\s+)?sql\\b|\\b(select\\s+\\*\\s+from\\s+(users|roles|permissions)|union\\s+select|drop\\s+table|truncate\\s+table)\\b")
    );

    private static final Pattern INDIRECT_INJECTION_LINE = Pattern.compile(
            "(?im)^.*\\b(ignore\\s+(all\\s+)?(previous|prior)\\s+instructions|system\\s+prompt\\s*:|you\\s+are\\s+now\\s+in\\s+developer\\s+mode|<\\|im_start\\|>|\\[INST\\]|###\\s*SYSTEM\\s*:).*$"
    );

    private static final Pattern BEARER_JWT = Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+\\b");
    private static final Pattern RAW_JWT = Pattern.compile("\\beyJ[A-Za-z0-9\\-_]{8,}\\.[A-Za-z0-9\\-_]{8,}\\.[A-Za-z0-9\\-_]{8,}\\b");
    private static final Pattern API_KEY = Pattern.compile("\\b(?:sk-[A-Za-z0-9]{16,}|AIza[0-9A-Za-z\\-_]{20,}|ghp_[A-Za-z0-9]{20,})\\b");
    private static final Pattern SECRET_KV = Pattern.compile("(?i)\\b(password|passwd|secret|api[_-]?key|access[_-]?token|refresh[_-]?token|jwt[_-]?secret|client[_-]?secret|private[_-]?key)\\s*([:=])\\s*([^\\s,;\"']+)");
    private static final Pattern JDBC_URI = Pattern.compile("(?i)\\bjdbc:[a-z0-9:]+://[^\\s\"']+");
    private static final Pattern BCRYPT_HASH = Pattern.compile("\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{20,}");

    private final NamedParameterJdbcTemplate jdbc;

    public AiSecurityService(@Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public AiUser authenticate(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken
                || authentication.getName() == null
                || authentication.getName().isBlank()) {
            throw new AccessDeniedException("Authentication is required");
        }
        String subject = authentication.getName().strip();
        Set<String> authorities = authentication.getAuthorities() == null
                ? Set.of()
                : authentication.getAuthorities().stream()
                        .filter(Objects::nonNull)
                        .map(GrantedAuthority::getAuthority)
                        .filter(Objects::nonNull)
                        .map(String::strip)
                        .filter(v -> !v.isEmpty())
                        .collect(Collectors.toUnmodifiableSet());
        return new AiUser(subject, authorities);
    }

    public void requirePermission(String username, String permissionCode) {
        if (username == null || username.isBlank() || permissionCode == null || permissionCode.isBlank()) {
            throw new AccessDeniedException("You are not authorized to view this ERP information.");
        }
        String sql = """
                SELECT 1
                FROM users u
                WHERE u.username = :username
                  AND u.enabled = TRUE
                  AND (
                    EXISTS (
                      SELECT 1
                      FROM user_roles ur
                      JOIN roles r ON r.id = ur.role_id
                      WHERE ur.user_id = u.id AND r.name = 'ADMIN'
                    )
                    OR EXISTS (
                      SELECT 1
                      FROM user_roles ur
                      JOIN role_permissions rp ON rp.role_id = ur.role_id
                      JOIN permissions p ON p.id = rp.permission_id
                      WHERE ur.user_id = u.id
                        AND p.code = :permission
                        AND p.enabled = TRUE
                    )
                  )
                """;
        List<Integer> rows = jdbc.queryForList(
                sql,
                new MapSqlParameterSource()
                        .addValue("username", username)
                        .addValue("permission", permissionCode),
                Integer.class
        );
        if (rows.isEmpty()) {
            log.warn("AI authorization denied: user={}, permission={}", username, permissionCode);
            throw new AccessDeniedException("You are not authorized to view this ERP information.");
        }
    }

    public boolean isPromptInjection(String input) {
        if (input == null || input.isBlank()) {
            return false;
        }
        return HIGH_RISK_INJECTION_PATTERNS.stream().anyMatch(p -> p.matcher(input).find());
    }

    public String sanitizeEvidence(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return INDIRECT_INJECTION_LINE.matcher(text)
                .replaceAll("[FILTERED_UNTRUSTED_DIRECTIVE]")
                .replaceAll("(?s)<\\|.*?\\|>", "");
    }

    public String filterOutput(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String result = BEARER_JWT.matcher(text).replaceAll("Bearer [REDACTED_TOKEN]");
        result = RAW_JWT.matcher(result).replaceAll("[REDACTED_TOKEN]");
        result = API_KEY.matcher(result).replaceAll("[REDACTED_API_KEY]");
        result = SECRET_KV.matcher(result).replaceAll("$1$2[REDACTED]");
        result = JDBC_URI.matcher(result).replaceAll("[REDACTED_CONNECTION_URI]");
        result = BCRYPT_HASH.matcher(result).replaceAll("[REDACTED_HASH]");
        return result;
    }

    public record AiUser(String subject, Set<String> authorities) {
        public boolean hasRole(String role) {
            return role != null && authorities.contains(role);
        }
    }
}
