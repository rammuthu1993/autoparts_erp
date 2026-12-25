package com.autoparts.erp.inventory.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record BatchStockAdjustmentRequest(
        @NotBlank(message = "Adjustment type is required (INCREASE or DECREASE)")
        String adjustmentType,

        @NotNull(message = "Quantity is required")
        @DecimalMin(value = "0.001", message = "Quantity must be greater than zero")
        @Digits(integer = 9, fraction = 3, message = "Quantity supports up to 3 decimal places")
        BigDecimal quantity,

        @NotBlank(message = "Adjustment reason is required")
        @Size(max = 250, message = "Adjustment reason cannot exceed 250 characters")
        String reason,

        @Size(max = 500, message = "Notes cannot exceed 500 characters")
        String notes,

        UUID productUuid
) {
    public BatchStockAdjustmentRequest(String adjustmentType, BigDecimal quantity, String reason, String notes) {
        this(adjustmentType, quantity, reason, notes, null);
    }
}
