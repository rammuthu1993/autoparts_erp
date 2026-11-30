package com.autoparts.erp.ai.rag.domain;

import java.util.List;

/**
 * Evidence returned by the knowledge retrieval layer.
 */
public record KnowledgeEvidence(List<KnowledgeChunk> chunks) {

    public KnowledgeEvidence {
        chunks = chunks == null ? List.of() : List.copyOf(chunks);
    }

    public boolean isEmpty() {
        return chunks.isEmpty();
    }

    public int size() {
        return chunks.size();
    }
}
