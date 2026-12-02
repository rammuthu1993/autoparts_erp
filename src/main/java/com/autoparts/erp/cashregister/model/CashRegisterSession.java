package com.autoparts.erp.cashregister.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.CashSessionStatus;
import com.autoparts.erp.cashregister.enums.FundType;

public record CashRegisterSession(
    Long id,
    UUID uuid,
    Long cashRegisterId,
    String registerName,
    FundType fundType,
    Long openedBy,
    String openedByUsername,
    OffsetDateTime openedAt,
    BigDecimal openingBalance,
    String openingNotes,
    Long closedBy,
    String closedByUsername,
    OffsetDateTime closedAt,
    BigDecimal expectedClosingBalance,
    BigDecimal actualClosingBalance,
    BigDecimal differenceAmount,
    String differenceReason,
    CashSessionStatus status
) {
    public CashRegisterSession(
        Long id,
        UUID uuid,
        Long cashRegisterId,
        String registerName,
        Long openedBy,
        OffsetDateTime openedAt,
        BigDecimal openingBalance,
        Long closedBy,
        OffsetDateTime closedAt,
        BigDecimal expectedClosingBalance,
        BigDecimal actualClosingBalance,
        BigDecimal differenceAmount,
        CashSessionStatus status
    ) {
        this(
            id, uuid, cashRegisterId, registerName, FundType.PETTY_CASH,
            openedBy, null, openedAt, openingBalance, null,
            closedBy, null, closedAt, expectedClosingBalance,
            actualClosingBalance, differenceAmount, null, status
        );
    }
}