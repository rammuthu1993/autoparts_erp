package com.autoparts.erp.ai.dto;

import java.time.Instant;
import java.util.UUID;

public record KnowledgeDocumentDto(
        UUID id,
        String documentCode,
        String title,
        String documentType,
        String contentFormat,
        int version,
        String requiredRole,
        boolean active,
        String approvalStatus,
        String approvedBy,
        Instant approvedAt,
        String rejectedBy,
        Instant rejectedAt,
        Instant effectiveFrom,
        Instant effectiveUntil,
        String ingestionStatus,
        String ingestionError,
        String embeddingModel,
        Integer embeddingDimensions,
        String fileName,
        String fileHashSha256,
        long fileSizeBytes,
        long chunkCount,
        String createdBy,
        Instant createdAt,
        Instant updatedAt
) {
}
