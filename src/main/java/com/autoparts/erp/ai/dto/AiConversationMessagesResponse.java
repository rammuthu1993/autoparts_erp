
package com.autoparts.erp.ai.dto;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable API response containing messages for a conversation.
 *
 * <p>Messages are returned in the chronological order defined by the
 * application service. The collection is defensively copied to prevent
 * external modification.</p>
 */
public record AiConversationMessagesResponse(
        UUID conversationId,
        List<AiMessageResponse> messages
) {

    public AiConversationMessagesResponse {
        Objects.requireNonNull(
                conversationId,
                "Conversation ID is required."
        );

        Objects.requireNonNull(
                messages,
                "Conversation messages are required."
        );

        messages = List.copyOf(messages);

        if (messages.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException(
                    "Conversation messages must not contain null elements."
            );
        }
    }
}
