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
    private volatile boolean endpointUnsupported = false;

    public EmbeddingService(ObjectProvider<EmbeddingModel> embeddingModelProvider) {
        this.embeddingModel = embeddingModelProvider != null ? embeddingModelProvider.getIfAvailable() : null;
    }

    public boolean isAvailable() {
        return embeddingModel != null && !endpointUnsupported;
    }

    public Optional<float[]> embed(String text) {
        if (!isAvailable() || text == null || text.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(embeddingModel.embed(text));
        } catch (Exception ex) {
            handleEmbeddingFailure("Embedding generation failed; falling back to keyword search", ex);
            return Optional.empty();
        }
    }

    public List<float[]> embedBatch(List<String> texts) {
        if (!isAvailable() || texts == null || texts.isEmpty()) {
            return List.of();
        }
        try {
            return embeddingModel.embed(texts);
        } catch (Exception ex) {
            handleEmbeddingFailure("Batch embedding generation failed; continuing with keyword indexing", ex);
            return List.of();
        }
    }

    private void handleEmbeddingFailure(String message, Exception ex) {
        String errMsg = ex.getMessage();
        if (errMsg != null && errMsg.contains("404")) {
            endpointUnsupported = true;
            log.info("{}: embedding endpoint returned 404 (keyword-only mode enabled)", message);
        } else {
            log.warn("{}: {}", message, errMsg);
        }
    }
}
