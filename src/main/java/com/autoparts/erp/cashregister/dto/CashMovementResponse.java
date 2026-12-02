package com.autoparts.erp.cashregister.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;
import com.autoparts.erp.cashregister.enums.FundType;

public record CashMovementResponse(
    UUID uuid,
    FundType fundType,
    CashMovementType movementType,
    CashMovementSourceType sourceType,
    UUID sourceUuid,
    UUID transferReference,
    String referenceNumber,
    BigDecimal amount,
    String description,
    OffsetDateTime createdAt
) {
    public CashMovementResponse(
        UUID uuid,
        CashMovementType movementType,
        CashMovementSourceType sourceType,
        UUID sourceUuid,
        BigDecimal amount,
        String description,
        OffsetDateTime createdAt
    ) {
        this(
            uuid, FundType.PETTY_CASH, movementType, sourceType,
            sourceUuid, null, null, amount, description, createdAt
        );
    }
}