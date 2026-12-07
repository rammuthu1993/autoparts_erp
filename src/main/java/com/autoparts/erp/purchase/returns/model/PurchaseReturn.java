package com.autoparts.erp.purchase.returns.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record PurchaseReturn(
    Long id,
    UUID uuid,
    String returnNumber,
    Long purchaseId,
    OffsetDateTime returnDate,
    String reason,
    String notes,
    BigDecimal subtotal,
    BigDecimal discountTotal,
    BigDecimal taxTotal,
    BigDecimal totalReturnAmount,
    String returnStatus,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt
) {
    public PurchaseReturn(
        Long id,
        UUID uuid,
        String returnNumber,
        Long purchaseId,
        OffsetDateTime returnDate,
        String reason,
        String notes,
        BigDecimal subtotal,
        BigDecimal discountTotal,
        BigDecimal taxTotal,
        BigDecimal totalReturnAmount,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
    ) {
        this(id, uuid, returnNumber, purchaseId, returnDate, reason, notes,
            subtotal, discountTotal, taxTotal, totalReturnAmount,
            totalReturnAmount != null && totalReturnAmount.compareTo(BigDecimal.ZERO) > 0
                ? "RETURN_AMOUNT_SET"
                : "RETURN_AMOUNT_PENDING",
            createdAt, updatedAt);
    }
}
