package com.autoparts.erp.inventory.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record VelocityThresholdSettings(
        BigDecimal fastDailyDemandThreshold,
        int fastMinimumUnits,
        int fastSellingDays,
        BigDecimal mediumDailyDemandThreshold,
        int mediumMinimumUnits,
        int mediumSellingDays,
        OffsetDateTime updatedAt
) {}
