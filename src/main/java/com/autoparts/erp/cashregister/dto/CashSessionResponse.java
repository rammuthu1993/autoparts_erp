package com.autoparts.erp.cashregister.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.CashSessionStatus;
import com.autoparts.erp.cashregister.enums.FundType;

public record CashSessionResponse(
    UUID uuid,
    UUID registerUuid,
    String registerName,
    FundType fundType,
    BigDecimal openingBalance,
    BigDecimal totalCashIn,
    BigDecimal totalCashOut,
    BigDecimal expectedClosingBalance,
    BigDecimal actualClosingBalance,
    BigDecimal difference,
    CashSessionStatus status,
    OffsetDateTime openedAt,
    OffsetDateTime closedAt,
    String openedByUsername,
    String closedByUsername,
    String openingNotes,
    String differenceReason
) {
    public CashSessionResponse(
        UUID uuid,
        UUID registerUuid,
        String registerName,
        BigDecimal openingBalance,
        BigDecimal totalCashIn,
        BigDecimal totalCashOut,
        BigDecimal expectedClosingBalance,
        BigDecimal actualClosingBalance,
        BigDecimal difference,
        CashSessionStatus status,
        OffsetDateTime openedAt,
        OffsetDateTime closedAt
    ) {
        this(
            uuid, registerUuid, registerName, FundType.PETTY_CASH,
            openingBalance, totalCashIn, totalCashOut,
            expectedClosingBalance, actualClosingBalance, difference,
            status, openedAt, closedAt, null, null, null, null
        );
    }
}