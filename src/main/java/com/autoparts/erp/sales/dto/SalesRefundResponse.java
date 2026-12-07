package com.autoparts.erp.sales.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.sales.enums.PaymentMethod;

public record SalesRefundResponse(
    UUID uuid,
    PaymentMethod paymentMethod,
    FundType fundType,
    BigDecimal amount,
    String referenceNumber,
    OffsetDateTime refundDate,
    String notes,
    Long createdBy,
    String createdByUsername,
    UUID cashSessionUuid,
    String cashRegisterName,
    OffsetDateTime createdAt
) {
    public SalesRefundResponse(
        UUID uuid,
        PaymentMethod paymentMethod,
        BigDecimal amount,
        String referenceNumber,
        OffsetDateTime refundDate,
        String notes,
        OffsetDateTime createdAt
    ) {
        this(uuid, paymentMethod, null, amount, referenceNumber, refundDate, notes, null, null, null, null, createdAt);
    }

    public SalesRefundResponse(
        UUID uuid,
        PaymentMethod paymentMethod,
        FundType fundType,
        BigDecimal amount,
        String referenceNumber,
        OffsetDateTime refundDate,
        String notes,
        OffsetDateTime createdAt
    ) {
        this(uuid, paymentMethod, fundType, amount, referenceNumber, refundDate, notes, null, null, null, null, createdAt);
    }
}
