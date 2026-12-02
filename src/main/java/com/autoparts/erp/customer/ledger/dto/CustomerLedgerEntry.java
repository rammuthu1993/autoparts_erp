package com.autoparts.erp.customer.ledger.dto;

import com.autoparts.erp.cashregister.enums.FundType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CustomerLedgerEntry(
        UUID transactionUuid,
        String transactionType,
        FundType fundType,
        String referenceNumber,
        LocalDate transactionDate,
        BigDecimal salesAmount,
        BigDecimal paymentAmount,
        BigDecimal salesReturnAmount,
        BigDecimal balance
) {
    public CustomerLedgerEntry(
            UUID transactionUuid,
            String transactionType,
            String referenceNumber,
            LocalDate transactionDate,
            BigDecimal salesAmount,
            BigDecimal paymentAmount,
            BigDecimal salesReturnAmount,
            BigDecimal balance
    ) {
        this(transactionUuid, transactionType, null, referenceNumber, transactionDate, salesAmount, paymentAmount, salesReturnAmount, balance);
    }
}