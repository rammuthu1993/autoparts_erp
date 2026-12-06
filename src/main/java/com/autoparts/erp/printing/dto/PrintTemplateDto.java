package com.autoparts.erp.printing.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record PrintTemplateDto(
        Long id,
        UUID uuid,
        String templateName,
        String documentType,
        String layoutType,
        Map<String, Object> templateConfig,
        boolean isDefault,
        boolean isEnabled,
        Instant createdAt,
        Instant updatedAt
) {
}
