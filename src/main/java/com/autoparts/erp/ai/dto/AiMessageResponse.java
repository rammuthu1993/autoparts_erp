
package com.autoparts.erp.ai.dto;

import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable API response representing a persisted AI conversation message.
 *
 * <p>Exposes only public message information and excludes internal
 * persistence, execution, and security details.</p>
 */
public record AiMessageResponse(
        Long id,
        String role,
        String content,
        OffsetDateTime createdAt
) {

    public AiMessageResponse {
        Objects.requireNonNull(id, "Message ID is required.");

        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Message ID must be positive."
            );
        }

        Objects.requireNonNull(role, "Message role is required.");

        role = role.strip().toUpperCase(Locale.ROOT);

        if (role.isEmpty()) {
            throw new IllegalArgumentException(
                    "Message role must not be blank."
            );
        }

        Objects.requireNonNull(content, "Message content is required.");

        if (content.isBlank()) {
            throw new IllegalArgumentException(
                    "Message content must not be blank."
            );
        }

        Objects.requireNonNull(
                createdAt,
                "Message creation timestamp is required."
        );
    }
}
