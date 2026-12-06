package com.autoparts.erp.printing.dto;

import jakarta.validation.constraints.NotNull;

public record PrinterStatusPatchRequest(
        @NotNull(message = "Enabled status is required.")
        Boolean isEnabled
) {
}
