package com.autoparts.erp.ai.dto;

import java.util.UUID;

public record CitationDto(
        UUID documentId,
        String documentCode,
        String title,
        int version,
        String sectionTitle,
        Integer pageNumber,
        String excerpt
) {
}
