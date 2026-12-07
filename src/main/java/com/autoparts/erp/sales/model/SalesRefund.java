package com.autoparts.erp.sales.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.sales.enums.PaymentMethod;

public record SalesRefund(
    Long id,
    UUID uuid,
    Long salesReturnId,
    PaymentMethod paymentMethod,
    FundType fundType,
    BigDecimal amount,
    String referenceNumber,
    OffsetDateTime refundDate,
    String notes,
    String idempotencyKey,
    Long createdBy,
    OffsetDateTime createdAt
) {
    public SalesRefund(
        Long id,
        UUID uuid,
        Long salesReturnId,
        PaymentMethod paymentMethod,
        BigDecimal amount,
        String referenceNumber,
        OffsetDateTime refundDate,
        String notes,
        OffsetDateTime createdAt
    ) {
        this(id, uuid, salesReturnId, paymentMethod, null, amount, referenceNumber, refundDate, notes, null, null, createdAt);
    }

    public SalesRefund(
        Long id,
        UUID uuid,
        Long salesReturnId,
        PaymentMethod paymentMethod,
        FundType fundType,
        BigDecimal amount,
        String referenceNumber,
        OffsetDateTime refundDate,
        String notes,
        OffsetDateTime createdAt
    ) {
        this(id, uuid, salesReturnId, paymentMethod, fundType, amount, referenceNumber, refundDate, notes, null, null, createdAt);
    }
}
