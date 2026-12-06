package com.autoparts.erp.printing.dto;

import java.time.Instant;
import java.util.UUID;

public record PrintJobDto(
        Long id,
        UUID uuid,
        String documentType,
        String documentId,
        String documentNumber,
        Long printerDeviceId,
        String printerNameSnapshot,
        Long printProfileId,
        String profileNameSnapshot,
        int copies,
        String executionEnvironment,
        String status,
        String errorMessage,
        String requestedBy,
        Instant requestedAt,
        Instant completedAt
) {
}
