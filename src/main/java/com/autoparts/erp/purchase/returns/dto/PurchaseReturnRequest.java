package com.autoparts.erp.purchase.returns.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.purchase.returns.enums.SupplierRefundPaymentMethod;
import jakarta.validation.constraints.DecimalMin;

public record PurchaseReturnRequest(

    @NotBlank(message = "Return reason is required")
    @Size(max = 500, message = "Reason cannot exceed 500 characters")
    String reason,

    @Size(max = 1000, message = "Notes cannot exceed 1000 characters")
    String notes,

    @NotEmpty(message = "At least one product is required")
    List<@Valid PurchaseReturnProductRequest> products,

    @DecimalMin(value = "0.01", message = "Return amount must be greater than zero")
    BigDecimal returnAmount,

    @DecimalMin(value = "0.00", message = "Immediate refund amount cannot be negative")
    BigDecimal immediateRefundAmount,

    SupplierRefundPaymentMethod refundPaymentMethod,
    FundType refundFundType,

    OffsetDateTime refundDate,

    @Size(max = 100, message = "Reference number cannot exceed 100 characters")
    String refundReferenceNumber,

    @Size(max = 500, message = "Refund notes cannot exceed 500 characters")
    String refundNotes,

    @Size(max = 100, message = "Idempotency key cannot exceed 100 characters")
    String refundIdempotencyKey

) {
    public PurchaseReturnRequest(
        String reason,
        String notes,
        List<PurchaseReturnProductRequest> products,
        BigDecimal returnAmount,
        BigDecimal immediateRefundAmount,
        SupplierRefundPaymentMethod refundPaymentMethod,
        FundType refundFundType,
        String refundReferenceNumber,
        String refundNotes
    ) {
        this(reason, notes, products, returnAmount, immediateRefundAmount, refundPaymentMethod,
            refundFundType, null, refundReferenceNumber, refundNotes, null);
    }
}
