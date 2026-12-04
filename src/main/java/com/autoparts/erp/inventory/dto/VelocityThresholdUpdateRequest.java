package com.autoparts.erp.inventory.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record VelocityThresholdUpdateRequest(
        @NotNull @DecimalMin(value = "0.001") BigDecimal fastDailyDemandThreshold,
        @NotNull @Min(1) Integer fastMinimumUnits,
        @NotNull @Min(1) Integer fastSellingDays,
        @NotNull @DecimalMin(value = "0.001") BigDecimal mediumDailyDemandThreshold,
        @NotNull @Min(1) Integer mediumMinimumUnits,
        @NotNull @Min(1) Integer mediumSellingDays
) {}
