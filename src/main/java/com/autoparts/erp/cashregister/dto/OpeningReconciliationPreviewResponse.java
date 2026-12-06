package com.autoparts.erp.cashregister.dto;

import com.autoparts.erp.cashregister.enums.FundType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record OpeningReconciliationPreviewResponse(
        UUID registerUuid,
        String registerName,
        FundType fundType,
        LocalDate businessDate,
        boolean hasPreviousClosing,
        UUID previousSessionUuid,
        OffsetDateTime previousClosedAt,
        BigDecimal previousClosingBalance,
        BigDecimal expectedOpeningBalance,
        BigDecimal toleranceAmount,
        boolean requireApprovalAboveTolerance,
        CashOpeningReconciliationResponse latestReconciliation
) {
}
