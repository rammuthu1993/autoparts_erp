package com.autoparts.erp.cashregister.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;
import com.autoparts.erp.cashregister.enums.FundType;

public record CashRegisterMovement(
    Long id,
    UUID uuid,
    Long sessionId,
    FundType fundType,
    CashMovementType movementType,
    CashMovementSourceType sourceType,
    UUID sourceUuid,
    UUID transferReference,
    String referenceNumber,
    BigDecimal amount,
    String description,
    Long createdBy,
    OffsetDateTime createdAt
) {
    public CashRegisterMovement(
        Long id,
        UUID uuid,
        Long sessionId,
        CashMovementType movementType,
        CashMovementSourceType sourceType,
        UUID sourceUuid,
        BigDecimal amount,
        String description,
        Long createdBy,
        OffsetDateTime createdAt
    ) {
        this(
            id, uuid, sessionId, FundType.PETTY_CASH,
            movementType, sourceType, sourceUuid, null, null,
            amount, description, createdBy, createdAt
        );
    }
}