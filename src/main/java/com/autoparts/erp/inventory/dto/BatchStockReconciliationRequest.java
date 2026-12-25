package com.autoparts.erp.inventory.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record BatchStockReconciliationRequest(
        @NotNull(message = "Physical counted quantity is required")
        @DecimalMin(value = "0.000", message = "Physical quantity cannot be negative")
        @Digits(integer = 9, fraction = 3, message = "Physical quantity supports up to 3 decimal places")
        BigDecimal physicalQuantity,

        @NotBlank(message = "Reconciliation reason is required")
        @Size(max = 250, message = "Reason must not exceed 250 characters")
        String reason,

        @Size(max = 500, message = "Notes must not exceed 500 characters")
        String notes,

        UUID productUuid
) {
    public BatchStockReconciliationRequest(BigDecimal physicalQuantity, String reason, String notes) {
        this(physicalQuantity, reason, notes, null);
    }
}
