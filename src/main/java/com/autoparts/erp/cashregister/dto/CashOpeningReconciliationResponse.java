package com.autoparts.erp.cashregister.dto;

import com.autoparts.erp.cashregister.enums.FundType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CashOpeningReconciliationResponse(
        UUID uuid,
        UUID registerUuid,
        String registerName,
        FundType fundType,
        LocalDate businessDate,
        UUID previousSessionUuid,
        UUID openedSessionUuid,
        BigDecimal expectedOpeningBalance,
        BigDecimal actualOpeningBalance,
        BigDecimal differenceAmount,
        String varianceType,
        String reasonCode,
        String explanation,
        String approvalStatus,
        BigDecimal toleranceApplied,
        String openingNotes,
        String submittedByUsername,
        Instant submittedAt,
        String reviewedByUsername,
        Instant reviewedAt,
        String rejectionReason,
        UUID linkedExpenseUuid,
        UUID linkedMovementUuid
) {
}
