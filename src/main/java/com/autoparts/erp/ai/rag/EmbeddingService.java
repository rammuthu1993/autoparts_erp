package com.autoparts.erp.ai.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Generates vector embeddings via Spring AI's EmbeddingModel when configured.
 * Falls back gracefully to empty Optional when only keyword retrieval is enabled.
 */
@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);
    private final EmbeddingModel embeddingModel;

    public EmbeddingService(ObjectProvider<EmbeddingModel> embeddingModelProvider) {
        this.embeddingModel = embeddingModelProvider != null ? embeddingModelProvider.getIfAvailable() : null;
    }

    public boolean isAvailable() {
        return embeddingModel != null;
    }

    public Optional<float[]> embed(String text) {
        if (embeddingModel == null || text == null || text.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(embeddingModel.embed(text));
        } catch (Exception ex) {
            log.warn("Embedding generation failed; falling back to keyword search: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    public List<float[]> embedBatch(List<String> texts) {
        if (embeddingModel == null || texts == null || texts.isEmpty()) {
            return List.of();
        }
        try {
            return embeddingModel.embed(texts);
        } catch (Exception ex) {
            log.warn("Batch embedding generation failed: {}", ex.getMessage());
            return List.of();
        }
    }
}
