package com.autoparts.erp.ai.dto;

import java.time.Instant;

public record DocumentUploadRequest(
        String documentCode,
        String title,
        String documentType,
        String requiredRole,
        Boolean autoApprove,
        Instant effectiveFrom,
        Instant effectiveUntil
) {
}
