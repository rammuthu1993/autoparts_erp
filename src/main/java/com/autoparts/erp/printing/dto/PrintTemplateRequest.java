package com.autoparts.erp.printing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record PrintTemplateRequest(
        @NotBlank(message = "Template name is required.")
        @Size(max = 120)
        String templateName,

        @NotBlank(message = "Document type is required.")
        @Size(max = 48)
        String documentType,

        @NotBlank(message = "Layout type is required.")
        String layoutType,

        Map<String, Object> templateConfig,
        Boolean isDefault,
        Boolean isEnabled
) {
}
