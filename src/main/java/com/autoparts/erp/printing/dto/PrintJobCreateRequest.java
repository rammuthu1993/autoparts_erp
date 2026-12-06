package com.autoparts.erp.printing.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PrintJobCreateRequest(
        @NotBlank(message = "Document type is required.")
        @Size(max = 48)
        String documentType,

        @Size(max = 80) String documentId,
        @Size(max = 100) String documentNumber,
        Long printerDeviceId,
        @Size(max = 120) String printerNameSnapshot,
        Long printProfileId,
        @Size(max = 120) String profileNameSnapshot,

        @NotNull @Min(1) @Max(20) Integer copies,

        @NotBlank(message = "Execution environment is required.")
        String executionEnvironment,

        @NotBlank(message = "Status is required.")
        String status,

        @Size(max = 2000) String errorMessage
) {
}
