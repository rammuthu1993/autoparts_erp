package com.autoparts.erp.ai;

import com.autoparts.erp.ai.application.ConversationExecutionGuard;
import com.autoparts.erp.ai.exception.AiExecutionInProgressException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ConversationExecutionGuardUnitTest {

    @Test
    void preventsConcurrentExecutionForSameConversation() {
        var guard = new ConversationExecutionGuard();
        UUID id = UUID.randomUUID();

        try (var ignored = guard.acquire(id)) {
            assertThrows(AiExecutionInProgressException.class, () -> guard.acquire(id));
        }

        assertDoesNotThrow(() -> {
            try (var ignored = guard.acquire(id)) {
                // Lock is available again after the first lease is closed.
            }
        });
    }

    @Test
    void rejectsNullConversationId() {
        var guard = new ConversationExecutionGuard();
        assertThrows(NullPointerException.class, () -> guard.acquire(null));
    }
}
