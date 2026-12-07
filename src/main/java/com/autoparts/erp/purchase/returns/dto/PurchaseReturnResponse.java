package com.autoparts.erp.purchase.returns.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record PurchaseReturnResponse(
    UUID uuid,
    String returnNumber,
    UUID purchaseUuid,
    String purchaseNumber,
    String supplierName,
    OffsetDateTime returnDate,
    String reason,
    String notes,
    BigDecimal subtotal,
    BigDecimal discountTotal,
    BigDecimal taxTotal,
    BigDecimal totalReturnAmount,
    String returnStatus,
    String amountStatus,
    String settlementStatus,
    BigDecimal refundedAmount,
    BigDecimal appliedAmount,
    BigDecimal outstandingAmount,
    List<PurchaseReturnProductResponse> products,
    SupplierCreditResponse supplierCredit,
    List<SupplierRefundResponse> refundHistory,
    OffsetDateTime createdAt
) {
    public PurchaseReturnResponse(
        UUID uuid,
        String returnNumber,
        UUID purchaseUuid,
        String purchaseNumber,
        OffsetDateTime returnDate,
        String reason,
        String notes,
        BigDecimal subtotal,
        BigDecimal discountTotal,
        BigDecimal taxTotal,
        BigDecimal totalReturnAmount,
        List<PurchaseReturnProductResponse> products,
        SupplierCreditResponse supplierCredit,
        OffsetDateTime createdAt
    ) {
        this(
            uuid,
            returnNumber,
            purchaseUuid,
            purchaseNumber,
            null,
            returnDate,
            reason,
            notes,
            subtotal,
            discountTotal,
            taxTotal,
            totalReturnAmount,
            supplierCredit != null ? "RETURN_AMOUNT_SET" : "RETURN_AMOUNT_PENDING",
            supplierCredit != null ? "RETURN_AMOUNT_SET" : "RETURN_AMOUNT_PENDING",
            "PENDING",
            supplierCredit != null ? supplierCredit.refundedAmount() : BigDecimal.ZERO,
            supplierCredit != null ? supplierCredit.appliedAmount() : BigDecimal.ZERO,
            supplierCredit != null ? supplierCredit.availableAmount() : BigDecimal.ZERO,
            products,
            supplierCredit,
            supplierCredit != null && supplierCredit.refunds() != null ? supplierCredit.refunds() : List.of(),
            createdAt
        );
    }
}
