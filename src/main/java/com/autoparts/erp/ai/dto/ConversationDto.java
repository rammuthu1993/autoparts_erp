package com.autoparts.erp.ai.dto;

import java.time.Instant;
import java.util.UUID;

public record ConversationDto(
        UUID id,
        String title,
        Instant createdAt,
        Instant updatedAt
) {
}
