package com.autoparts.erp.purchase.dto;

import com.autoparts.erp.purchase.enums.PurchasePaymentStatus;
import com.autoparts.erp.purchase.model.PurchaseStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record PurchaseResponse(
    Long id,
    UUID uuid,
    String purchaseNumber,
    Long supplierId,
    String supplierName,
    String supplierInvoiceNo,
    LocalDate purchaseDate,
    PurchaseStatus status,
    String returnStatus,
    BigDecimal subtotal,
    BigDecimal discountTotal,
    BigDecimal taxTotal,
    BigDecimal grandTotal,
    BigDecimal totalReturnAmount,
    BigDecimal totalRefundedAmount,
    BigDecimal totalCreditAppliedAmount,
    BigDecimal outstandingRefundAmount,
    BigDecimal paidAmount,
    BigDecimal balanceAmount,
    PurchasePaymentStatus paymentStatus,
    String notes,
    List<PurchaseProductResponse> products,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    OffsetDateTime receivedAt
) {
    public PurchaseResponse(
        Long id,
        UUID uuid,
        String purchaseNumber,
        Long supplierId,
        String supplierName,
        String supplierInvoiceNo,
        LocalDate purchaseDate,
        PurchaseStatus status,
        BigDecimal subtotal,
        BigDecimal discountTotal,
        BigDecimal taxTotal,
        BigDecimal grandTotal,
        String notes,
        List<PurchaseProductResponse> products,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime receivedAt
    ) {
        this(id, uuid, purchaseNumber, supplierId, supplierName, supplierInvoiceNo, purchaseDate, status,
            "NO_RETURN", subtotal, discountTotal, taxTotal, grandTotal,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, grandTotal != null ? grandTotal : BigDecimal.ZERO, PurchasePaymentStatus.UNPAID,
            notes, products, createdAt, updatedAt, receivedAt);
    }

    public PurchaseResponse(
        Long id,
        UUID uuid,
        String purchaseNumber,
        Long supplierId,
        String supplierName,
        String supplierInvoiceNo,
        LocalDate purchaseDate,
        PurchaseStatus status,
        String returnStatus,
        BigDecimal subtotal,
        BigDecimal discountTotal,
        BigDecimal taxTotal,
        BigDecimal grandTotal,
        BigDecimal totalReturnAmount,
        BigDecimal totalRefundedAmount,
        BigDecimal totalCreditAppliedAmount,
        BigDecimal outstandingRefundAmount,
        String notes,
        List<PurchaseProductResponse> products,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime receivedAt
    ) {
        this(id, uuid, purchaseNumber, supplierId, supplierName, supplierInvoiceNo, purchaseDate, status,
            returnStatus, subtotal, discountTotal, taxTotal, grandTotal,
            totalReturnAmount, totalRefundedAmount, totalCreditAppliedAmount, outstandingRefundAmount,
            BigDecimal.ZERO, grandTotal != null ? grandTotal : BigDecimal.ZERO, PurchasePaymentStatus.UNPAID,
            notes, products, createdAt, updatedAt, receivedAt);
    }
}
