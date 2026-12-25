package com.autoparts.erp.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ProductBatchReconciliationRequest(
        @NotEmpty(message = "At least one MRP batch count is required")
        List<@Valid BatchCountItem> items,

        @NotBlank(message = "Reconciliation reason is required")
        @Size(max = 250, message = "Reason must not exceed 250 characters")
        String reason,

        @Size(max = 500, message = "Notes cannot exceed 500 characters")
        String notes
) {
    public record BatchCountItem(
            @NotNull(message = "Batch UUID is required")
            UUID batchUuid,

            @NotNull(message = "Physical counted quantity is required")
            @DecimalMin(value = "0.000", message = "Physical quantity cannot be negative")
            @Digits(integer = 9, fraction = 3, message = "Physical quantity supports up to 3 decimal places")
            BigDecimal physicalQuantity
    ) {}
}
