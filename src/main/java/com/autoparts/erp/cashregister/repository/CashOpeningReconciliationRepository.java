package com.autoparts.erp.cashregister.repository;

import com.autoparts.erp.cashregister.dto.CashOpeningReconciliationResponse;
import com.autoparts.erp.cashregister.dto.CashReconciliationSettingsDto;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.common.dto.PageResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import java.time.Instant;
public interface CashOpeningReconciliationRepository {

    record ClosedSessionSummary(Long id, UUID uuid, OffsetDateTime closedAt, BigDecimal actualClosingBalance) {}

    record ReconciliationRow(
            Long id,
            UUID uuid,
            Long cashRegisterId,
            UUID registerUuid,
            String registerName,
            FundType fundType,
            LocalDate businessDate,
            Long previousSessionId,
            UUID previousSessionUuid,
            Long openedSessionId,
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
            Long submittedBy,
            String submittedByUsername,
            Instant submittedAt,
            Long reviewedBy,
            String reviewedByUsername,
            Instant reviewedAt,
            String rejectionReason,
            UUID linkedExpenseUuid,
            UUID linkedMovementUuid
    ) {}

    CashReconciliationSettingsDto getSettings();

    CashReconciliationSettingsDto updateSettings(BigDecimal tolerance, boolean requireApprovalAboveTolerance, String username);

    Optional<ClosedSessionSummary> findLatestClosedSession(Long registerId, FundType fundType, OffsetDateTime beforeInstant);

    Optional<ReconciliationRow> findPendingForRegisterFundDate(Long registerId, FundType fundType, LocalDate businessDate);

    Optional<ReconciliationRow> findLatestForRegisterFundDate(Long registerId, FundType fundType, LocalDate businessDate);

    Optional<ReconciliationRow> findByUuid(UUID uuid);

    ReconciliationRow create(
            Long cashRegisterId,
            FundType fundType,
            LocalDate businessDate,
            Long previousSessionId,
            Long openedSessionId,
            BigDecimal expectedOpeningBalance,
            BigDecimal actualOpeningBalance,
            BigDecimal differenceAmount,
            String varianceType,
            String reasonCode,
            String explanation,
            String approvalStatus,
            BigDecimal toleranceApplied,
            String openingNotes,
            Long submittedBy,
            String submittedByUsername,
            UUID linkedExpenseUuid,
            UUID linkedMovementUuid
    );

    ReconciliationRow markApproved(Long id, Long openedSessionId, Long reviewerId, String reviewerUsername);

    ReconciliationRow markRejected(Long id, Long reviewerId, String reviewerUsername, String rejectionReason);

    PageResponse<CashOpeningReconciliationResponse> findPaged(String status, String fundType, int page, int size);
}
