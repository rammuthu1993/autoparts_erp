package com.autoparts.erp.ai;

import com.autoparts.erp.ai.security.AiUserContext;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AiUserContextUnitTest {

    @Test
    void trimsSubjectAndDefensivelyCopiesAuthorities() {
        var mutable = new HashSet<>(Set.of("ROLE_ADMIN"));
        var context = new AiUserContext(" alice ", mutable);

        mutable.add("ROLE_MANAGER");

        assertEquals("alice", context.subject());
        assertEquals(Set.of("ROLE_ADMIN"), context.authorities());
        assertTrue(context.hasAuthority("ROLE_ADMIN"));
        assertFalse(context.hasAuthority("ADMIN"));
        assertTrue(context.hasAnyAuthority("ROLE_CASHIER", "ROLE_ADMIN"));
    }

    @Test
    void rejectsBlankAndOversizedSubjects() {
        assertThrows(IllegalArgumentException.class,
                () -> new AiUserContext("  ", Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new AiUserContext("x".repeat(201), Set.of()));
    }

    @Test
    void normalizesNullAndBlankAuthorities() {
        assertEquals(Set.of(), new AiUserContext("alice", null).authorities());
        var context = new AiUserContext("alice", Set.of("ROLE_ADMIN", " "));
        assertEquals(Set.of("ROLE_ADMIN"), context.authorities());
    }

    @Test
    void exposesAnUnmodifiableAuthoritySet() {
        var context = new AiUserContext("alice", Set.of("ROLE_ADMIN"));
        assertThrows(UnsupportedOperationException.class,
                () -> context.authorities().add("ROLE_MANAGER"));
    }
}
