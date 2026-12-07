package com.autoparts.erp.purchase.returns.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record SupplierRefundResponse(
    UUID uuid,
    String paymentMethod,
    String fundType,
    BigDecimal amount,
    OffsetDateTime refundDate,
    String referenceNumber,
    String notes,
    Long createdBy,
    String createdByUsername,
    UUID cashSessionUuid,
    String cashRegisterName
) {}
