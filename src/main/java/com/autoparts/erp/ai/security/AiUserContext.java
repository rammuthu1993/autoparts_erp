package com.autoparts.erp.ai.security;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable, authenticated identity context passed to AI application services.
 *
 * <p>This object is a snapshot of the identity and authorities supplied by
 * Spring Security. It is not itself an authorization mechanism; sensitive
 * operations must still enforce permissions at their execution boundary.</p>
 */
public record AiUserContext(
        String subject,
        Set<String> authorities
) {
    public AiUserContext {
        subject = normalizeSubject(subject);
        authorities = normalizeAuthorities(authorities);
    }

    private static String normalizeSubject(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Authenticated subject is required");
        }

        String normalized = value.strip();
        if (normalized.length() > 200) {
            throw new IllegalArgumentException("Authenticated subject exceeds maximum length");
        }
        return normalized;
    }

    private static Set<String> normalizeAuthorities(Set<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }

        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String authority : values) {
            if (authority == null) {
                continue;
            }

            String value = authority.strip();
            if (value.isEmpty()) {
                continue;
            }
            if (value.length() > 100) {
                throw new IllegalArgumentException("Authority exceeds maximum length");
            }
            normalized.add(value);
        }

        return Collections.unmodifiableSet(normalized);
    }

    /**
     * Exact authority membership check. No implicit role-prefix conversion
     * is performed; callers should use Spring Security authority names such
     * as ROLE_ADMIN consistently.
     */
    public boolean hasAuthority(String authority) {
        return authority != null
                && !authority.isBlank()
                && authorities.contains(authority.strip());
    }

    public boolean hasAnyAuthority(String... requiredAuthorities) {
        if (requiredAuthorities == null || requiredAuthorities.length == 0) {
            return false;
        }

        for (String required : requiredAuthorities) {
            if (hasAuthority(required)) {
                return true;
            }
        }
        return false;
    }
}
