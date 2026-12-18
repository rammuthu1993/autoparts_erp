package com.autoparts.erp.ai.model;

import java.util.UUID;

public record KnowledgeChunkRecord(
        long chunkId,
        UUID documentId,
        String documentCode,
        String title,
        int version,
        String sectionTitle,
        String content,
        Integer pageNumber
) {
}
