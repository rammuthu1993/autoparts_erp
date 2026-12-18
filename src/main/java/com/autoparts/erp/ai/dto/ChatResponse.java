package com.autoparts.erp.ai.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ChatResponse(
        UUID conversationId,
        String response,
        Instant timestamp,
        List<CitationDto> citations
) {
}
