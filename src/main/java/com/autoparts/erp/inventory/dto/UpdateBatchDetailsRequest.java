package com.autoparts.erp.inventory.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public record UpdateBatchDetailsRequest(
        @NotNull(message = "Purchase rate is required")
        @DecimalMin(value = "0.00", message = "Purchase rate cannot be negative")
        @Digits(integer = 10, fraction = 2, message = "Purchase rate supports up to 2 decimal places")
        BigDecimal purchaseRate,
        @NotNull(message = "MRP is required")
        @DecimalMin(value = "0.01", message = "MRP must be greater than zero")
        @Digits(integer = 10, fraction = 2, message = "MRP supports up to 2 decimal places")
        BigDecimal mrp,
        @DecimalMin(value = "0.000", message = "Received quantity cannot be negative")
        @Digits(integer = 9, fraction = 3, message = "Received quantity supports up to 3 decimal places")
        BigDecimal qtyReceived
) {}