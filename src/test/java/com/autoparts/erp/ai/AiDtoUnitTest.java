package com.autoparts.erp.ai;

import com.autoparts.erp.ai.dto.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AiDtoUnitTest {

    @Test
    void chatResponseRequiresIdentityContentAndTimestamp() {
        assertThrows(NullPointerException.class,
                () -> new AiChatResponse(null, "answer", Instant.now()));
        assertThrows(IllegalArgumentException.class,
                () -> new AiChatResponse(UUID.randomUUID(), " ", Instant.now()));
    }

    @Test
    void messageResponseNormalizesRoleAndValidatesIdentity() {
        var message = new AiMessageResponse(
                1L, " user ", "hello",
                OffsetDateTime.now(ZoneOffset.UTC)
        );

        assertEquals("USER", message.role());
        assertThrows(IllegalArgumentException.class,
                () -> new AiMessageResponse(0L, "USER", "hello",
                        OffsetDateTime.now(ZoneOffset.UTC)));
        assertThrows(IllegalArgumentException.class,
                () -> new AiMessageResponse(1L, " ", "hello",
                        OffsetDateTime.now(ZoneOffset.UTC)));
    }

    @Test
    void conversationResponseRejectsInconsistentTimestamps() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        assertThrows(IllegalArgumentException.class,
                () -> new AiConversationResponse(
                        UUID.randomUUID(), "title", now, now.minusSeconds(1)
                ));
    }

    @Test
    void conversationMessagesResponseDefensivelyCopiesList() {
        var message = new AiMessageResponse(
                1L, "USER", "hello", OffsetDateTime.now(ZoneOffset.UTC)
        );
        var mutable = new java.util.ArrayList<>(List.of(message));
        var response = new AiConversationMessagesResponse(UUID.randomUUID(), mutable);
        mutable.clear();

        assertEquals(1, response.messages().size());
        assertThrows(UnsupportedOperationException.class,
                () -> response.messages().clear());
    }
}
