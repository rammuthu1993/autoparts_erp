package com.autoparts.erp.ai.dto;

import java.time.Instant;
import java.util.List;

public record MessageDto(
        long id,
        String role,
        String content,
        Instant createdAt,
        List<CitationDto> citations
) {
}
