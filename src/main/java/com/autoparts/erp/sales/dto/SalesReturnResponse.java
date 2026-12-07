package com.autoparts.erp.sales.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.autoparts.erp.sales.enums.SalesReturnStatus;

public record SalesReturnResponse(
    UUID uuid,
    String returnNumber,
    UUID saleUuid,
    String invoiceNumber,
    String customerName,
    OffsetDateTime returnDate,
    String reason,
    String notes,
    BigDecimal subtotal,
    BigDecimal discountAmount,
    BigDecimal taxableAmount,
    BigDecimal cgstAmount,
    BigDecimal sgstAmount,
    BigDecimal igstAmount,
    BigDecimal totalTaxAmount,
    BigDecimal totalReturnAmount,
    BigDecimal refundedAmount,
    BigDecimal refundableAmount,
    SalesReturnStatus status,
    String amountStatus,
    String settlementStatus,
    List<SalesReturnProductResponse> products,
    List<SalesRefundResponse> refunds,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt
) {
    public SalesReturnResponse(
        UUID uuid,
        String returnNumber,
        UUID saleUuid,
        String invoiceNumber,
        OffsetDateTime returnDate,
        String reason,
        String notes,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        BigDecimal taxableAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        BigDecimal totalTaxAmount,
        BigDecimal totalReturnAmount,
        BigDecimal refundedAmount,
        BigDecimal refundableAmount,
        SalesReturnStatus status,
        List<SalesReturnProductResponse> products,
        List<SalesRefundResponse> refunds,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
    ) {
        this(
            uuid, returnNumber, saleUuid, invoiceNumber, null, returnDate, reason, notes,
            subtotal, discountAmount, taxableAmount, cgstAmount, sgstAmount, igstAmount,
            totalTaxAmount, totalReturnAmount, refundedAmount, refundableAmount, status,
            totalReturnAmount != null && totalReturnAmount.compareTo(BigDecimal.ZERO) > 0
                ? "RETURN_AMOUNT_SET"
                : "RETURN_AMOUNT_PENDING",
            status == SalesReturnStatus.REFUNDED
                ? "FULLY_REFUNDED"
                : (status == SalesReturnStatus.PARTIALLY_REFUNDED ? "PARTIALLY_REFUNDED" : "PENDING"),
            products, refunds, createdAt, updatedAt
        );
    }
}
