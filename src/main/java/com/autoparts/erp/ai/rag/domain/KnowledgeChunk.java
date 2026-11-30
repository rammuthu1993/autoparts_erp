package com.autoparts.erp.ai.rag.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * A retrieved knowledge passage and its source-document metadata.
 */
public record KnowledgeChunk(
        long id,
        UUID documentId,
        String documentCode,
        String title,
        int version,
        String sectionTitle,
        String content,
        int tokenCount,
        double rank
) {
    public KnowledgeChunk {
        if (id < 0) {
            throw new IllegalArgumentException("id must not be negative");
        }
        Objects.requireNonNull(documentId, "documentId must not be null");
        documentCode = Objects.requireNonNullElse(documentCode, "").strip();
        title = Objects.requireNonNullElse(title, "").strip();
        sectionTitle = Objects.requireNonNullElse(sectionTitle, "General").strip();
        content = Objects.requireNonNullElse(content, "");
        if (version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
        if (tokenCount < 0) {
            throw new IllegalArgumentException("tokenCount must not be negative");
        }
        if (!Double.isFinite(rank)) {
            throw new IllegalArgumentException("rank must be finite");
        }
    }
}
