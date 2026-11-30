
package com.autoparts.erp.ai.dto;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable API response containing public conversation metadata.
 *
 * <p>Internal persistence details, execution state, and security information
 * are intentionally excluded.</p>
 */
public record AiConversationResponse(
        UUID id,
        String title,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {

    public AiConversationResponse {
        Objects.requireNonNull(id, "Conversation ID is required.");
        Objects.requireNonNull(title, "Conversation title is required.");
        Objects.requireNonNull(createdAt, "Creation timestamp is required.");
        Objects.requireNonNull(updatedAt, "Update timestamp is required.");

        title = title.strip();

        if (title.isEmpty()) {
            throw new IllegalArgumentException(
                    "Conversation title must not be blank."
            );
        }

        if (updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException(
                    "Update timestamp cannot be before creation timestamp."
            );
        }
    }
}
