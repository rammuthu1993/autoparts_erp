
package com.autoparts.erp.ai.dto;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable API response returned after processing an AI chat request.
 *
 * @param conversationId unique identifier of the conversation
 * @param response       generated assistant response
 * @param timestamp      UTC timestamp when the response was generated
 */
public record AiChatResponse(
        UUID conversationId,
        String response,
        Instant timestamp
) {

    public AiChatResponse {
        Objects.requireNonNull(
                conversationId,
                "Conversation ID is required."
        );

        Objects.requireNonNull(
                response,
                "Assistant response is required."
        );

        if (response.isBlank()) {
            throw new IllegalArgumentException(
                    "Assistant response must not be blank."
            );
        }

        Objects.requireNonNull(
                timestamp,
                "Response timestamp is required."
        );
    }
}
