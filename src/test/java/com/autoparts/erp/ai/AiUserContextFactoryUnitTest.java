package com.autoparts.erp.ai;

import com.autoparts.erp.ai.security.AiUserContextFactory;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AiUserContextFactoryUnitTest {

    private final AiUserContextFactory factory = new AiUserContextFactory();

    @Test
    void createsContextFromAuthenticatedPrincipal() {
        var authentication = new UsernamePasswordAuthenticationToken(
                "alice", "not-used",
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );

        var context = factory.from(authentication);

        assertEquals("alice", context.subject());
        assertTrue(context.hasAuthority("ROLE_ADMIN"));
    }

    @Test
    void rejectsNullAndUnauthenticatedAuthentication() {
        assertThrows(AccessDeniedException.class, () -> factory.from(null));

        var unauthenticated = new UsernamePasswordAuthenticationToken("alice", "password");
        assertThrows(AccessDeniedException.class, () -> factory.from(unauthenticated));
    }

    @Test
    void rejectsAnonymousAuthentication() {
        var anonymous = new AnonymousAuthenticationToken(
                "test-key",
                "anonymousUser",
                List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))
        );

        assertThrows(AccessDeniedException.class, () -> factory.from(anonymous));
    }
}
