package com.autoparts.erp.ai.model;

import java.util.UUID;

public record Citation(
        UUID documentId,
        String documentCode,
        String title,
        int version,
        String sectionTitle,
        Integer pageNumber,
        String excerpt
) {
}
