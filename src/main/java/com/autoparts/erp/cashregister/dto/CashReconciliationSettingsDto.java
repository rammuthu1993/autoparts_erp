package com.autoparts.erp.cashregister.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;

public record CashReconciliationSettingsDto(
        @NotNull(message = "Opening variance tolerance is required.")
        @DecimalMin(value = "0.00", message = "Tolerance cannot be negative.")
        BigDecimal openingVarianceTolerance,

        @NotNull(message = "Approval policy flag is required.")
        Boolean requireApprovalAboveTolerance,

        Instant updatedAt,
        String updatedBy
) {
}
