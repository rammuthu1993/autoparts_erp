package com.autoparts.erp.printing.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DocumentPrintMappingRequest(
        @NotBlank(message = "Document type is required.")
        @Size(max = 48, message = "Document type cannot exceed 48 characters.")
        String documentType,

        Long printerDeviceId,

        @NotNull(message = "Print profile is required.")
        Long printProfileId,

        @NotNull @Min(1) @Max(20) Integer defaultCopies,
        Boolean autoPrint,
        Boolean requirePreview,
        Boolean allowManualOverride,
        Boolean isEnabled
) {
}
