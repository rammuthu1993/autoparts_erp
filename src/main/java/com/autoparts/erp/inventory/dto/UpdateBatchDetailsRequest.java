package com.autoparts.erp.inventory.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public record UpdateBatchDetailsRequest(
        @NotNull @DecimalMin(value = "0.00") @Digits(integer = 10, fraction = 2)
        BigDecimal purchaseRate,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 10, fraction = 2)
        BigDecimal mrp,
        @NotNull @DecimalMin(value = "0.000") @Digits(integer = 9, fraction = 3)
        BigDecimal qtyReceived
) {}