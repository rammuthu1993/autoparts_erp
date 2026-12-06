package com.autoparts.erp.printing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PrintJobStatusUpdateRequest(
        @NotBlank(message = "Status is required.")
        String status,

        @Size(max = 2000)
        String errorMessage
) {
}
