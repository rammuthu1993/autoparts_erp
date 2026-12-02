package com.autoparts.erp.supplier.ledger.dto;

import com.autoparts.erp.cashregister.enums.FundType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record SupplierLedgerEntry(
        UUID transactionUuid,
        String transactionType,
        FundType fundType,
        String referenceNumber,
        LocalDate transactionDate,
        BigDecimal purchaseAmount,
        BigDecimal paymentAmount,
        BigDecimal purchaseReturnAmount,
        BigDecimal balance
) {
    public SupplierLedgerEntry(
            UUID transactionUuid,
            String transactionType,
            String referenceNumber,
            LocalDate transactionDate,
            BigDecimal purchaseAmount,
            BigDecimal paymentAmount,
            BigDecimal purchaseReturnAmount,
            BigDecimal balance
    ) {
        this(transactionUuid, transactionType, null, referenceNumber, transactionDate, purchaseAmount, paymentAmount, purchaseReturnAmount, balance);
    }
}