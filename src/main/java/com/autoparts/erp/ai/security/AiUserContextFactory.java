package com.autoparts.erp.ai.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Converts the Spring Security authentication for the current request into
 * the immutable identity context used by the AI application layer.
 */
@Component
public class AiUserContextFactory {

    public AiUserContext from(Authentication authentication) {
        if (!isAuthenticatedUser(authentication)) {
            throw new AccessDeniedException("Authentication is required");
        }

        String subject = authentication.getName();
        if (subject == null || subject.isBlank()) {
            throw new AccessDeniedException("Authenticated subject is unavailable");
        }

        Set<String> authorities = authentication.getAuthorities() == null
                ? Set.of()
                : authentication.getAuthorities().stream()
                        .filter(Objects::nonNull)
                        .map(GrantedAuthority::getAuthority)
                        .filter(Objects::nonNull)
                        .map(String::strip)
                        .filter(value -> !value.isEmpty())
                        .collect(Collectors.toUnmodifiableSet());

        try {
            return new AiUserContext(subject, authorities);
        } catch (IllegalArgumentException exception) {
            // Do not expose identity-validation details to the caller.
            throw new AccessDeniedException("Authenticated identity is invalid");
        }
    }

    private static boolean isAuthenticatedUser(Authentication authentication) {
        return authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
    }
}
