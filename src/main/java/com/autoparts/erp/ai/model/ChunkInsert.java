package com.autoparts.erp.ai.model;

public record ChunkInsert(
        int chunkIndex,
        String sectionTitle,
        String chunkText,
        int tokenCount,
        String chunkHashSha256,
        Integer pageNumber,
        float[] embedding,
        String embeddingModel,
        Integer embeddingDimensions
) {
}
