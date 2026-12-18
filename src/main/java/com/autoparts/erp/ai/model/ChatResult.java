package com.autoparts.erp.ai.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ChatResult(
        UUID conversationId,
        String response,
        Instant timestamp,
        List<Citation> citations
) {
}
