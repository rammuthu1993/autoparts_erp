package com.autoparts.erp.sales.dto;

import com.autoparts.erp.sales.enums.SalesPaymentStatus;
import com.autoparts.erp.sales.enums.SalesReturnStatus;
import com.autoparts.erp.sales.enums.SalesStatus;
import com.autoparts.erp.sales.enums.SupplyType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record SalesResponse(
    UUID uuid,
    String invoiceNumber,
    UUID customerUuid,
    String customerName,
    String customerPhone,
    String customerGstin,
    SupplyType supplyType,
    String placeOfSupply,
    String billingAddress,
    String shippingAddress,
    String customerReference,
    String paymentTerms,
    LocalDate dueDate,
    LocalDate saleDate,
    BigDecimal subtotal,
    BigDecimal discountAmount,
    BigDecimal taxableAmount,
    BigDecimal cgstAmount,
    BigDecimal sgstAmount,
    BigDecimal igstAmount,
    BigDecimal totalTaxAmount,
    BigDecimal packingForwardingAmount,
    BigDecimal grandTotal,
    BigDecimal roundOffAmount,
    BigDecimal paidAmount,
    BigDecimal balanceAmount,
    SalesStatus status,
    SalesPaymentStatus paymentStatus,
    SalesReturnStatus returnStatus,
    BigDecimal returnedAmount,
    BigDecimal refundedAmount,
    BigDecimal outstandingRefundAmount,
    String notes,
    String cancellationReason,
    String thermalBillNumber,
    List<SalesProductResponse> products,
    List<SalesPaymentResponse> payments,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    SellerProfileSnapshot sellerProfile,
    InvoiceDocumentSettings invoiceSettings,
    InvoiceValidationStatus invoiceValidation
) {
    public SalesResponse(
        UUID uuid,
        String invoiceNumber,
        UUID customerUuid,
        String customerName,
        String customerPhone,
        String customerGstin,
        SupplyType supplyType,
        String placeOfSupply,
        String billingAddress,
        String shippingAddress,
        String customerReference,
        String paymentTerms,
        LocalDate dueDate,
        LocalDate saleDate,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        BigDecimal taxableAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        BigDecimal totalTaxAmount,
        BigDecimal grandTotal,
        BigDecimal roundOffAmount,
        BigDecimal paidAmount,
        BigDecimal balanceAmount,
        SalesStatus status,
        SalesPaymentStatus paymentStatus,
        SalesReturnStatus returnStatus,
        BigDecimal returnedAmount,
        BigDecimal refundedAmount,
        BigDecimal outstandingRefundAmount,
        String notes,
        String cancellationReason,
        List<SalesProductResponse> products,
        List<SalesPaymentResponse> payments,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        SellerProfileSnapshot sellerProfile,
        InvoiceDocumentSettings invoiceSettings,
        InvoiceValidationStatus invoiceValidation
    ) {
        this(
            uuid, invoiceNumber, customerUuid, customerName, customerPhone, customerGstin,
            supplyType, placeOfSupply, billingAddress, shippingAddress, customerReference,
            paymentTerms, dueDate, saleDate, subtotal, discountAmount, taxableAmount,
            cgstAmount, sgstAmount, igstAmount, totalTaxAmount, BigDecimal.ZERO, grandTotal,
            roundOffAmount, paidAmount, balanceAmount, status, paymentStatus, returnStatus,
            returnedAmount, refundedAmount, outstandingRefundAmount, notes, cancellationReason,
            null, products, payments, createdAt, updatedAt, sellerProfile, invoiceSettings,
            invoiceValidation
        );
    }
    public SalesResponse(
        UUID uuid,
        String invoiceNumber,
        UUID customerUuid,
        String customerName,
        String customerPhone,
        String customerGstin,
        SupplyType supplyType,
        String placeOfSupply,
        String billingAddress,
        String shippingAddress,
        String customerReference,
        String paymentTerms,
        LocalDate dueDate,
        LocalDate saleDate,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        BigDecimal taxableAmount,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        BigDecimal totalTaxAmount,
        BigDecimal grandTotal,
        BigDecimal roundOffAmount,
        BigDecimal paidAmount,
        BigDecimal balanceAmount,
        SalesStatus status,
        SalesPaymentStatus paymentStatus,
        SalesReturnStatus returnStatus,
        BigDecimal returnedAmount,
        BigDecimal refundedAmount,
        BigDecimal outstandingRefundAmount,
        String notes,
        String cancellationReason,
        List<SalesProductResponse> products,
        List<SalesPaymentResponse> payments,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
    ) {
        this(
            uuid, invoiceNumber, customerUuid, customerName, customerPhone, customerGstin,
            supplyType, placeOfSupply, billingAddress, shippingAddress, customerReference,
            paymentTerms, dueDate, saleDate, subtotal, discountAmount, taxableAmount,
            cgstAmount, sgstAmount, igstAmount, totalTaxAmount, BigDecimal.ZERO, grandTotal, roundOffAmount,
            paidAmount, balanceAmount, status, paymentStatus, returnStatus, returnedAmount,
            refundedAmount, outstandingRefundAmount, notes, cancellationReason, null, products,
            payments, createdAt, updatedAt, null, null, null
        );
    }

    public record SellerProfileSnapshot(
        String businessName,
        String legalName,
        String gstin,
        String pan,
        String registeredAddress,
        String shopAddress,
        String city,
        String state,
        String stateCode,
        String pincode,
        String phone,
        String email,
        String logoUrl,
        String source,
        OffsetDateTime capturedAt
    ) {}

    public record InvoiceDocumentSettings(
        String printPageSize,
        int copyCount,
        boolean showGstBreakdown,
        boolean showHsnSac,
        String termsAndConditions,
        String footerText
    ) {}

    public record InvoiceValidationStatus(
        boolean sellerProfileComplete,
        boolean gstTaxInvoiceEligible,
        String documentTitle,
        List<String> missingSellerFields
    ) {}
}
