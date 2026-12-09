package com.autoparts.erp.sales.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.sales.enums.PaymentMethod;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

public record SalesReturnRequest(

    @NotBlank(message = "Return reason is required")
    @Size(
        max = 500,
        message = "Return reason cannot exceed 500 characters"
    )
    String reason,

    @Size(
        max = 1000,
        message = "Notes cannot exceed 1000 characters"
    )
    String notes,

    @NotEmpty(message = "At least one product must be returned")
    List<@Valid SalesReturnProductRequest> products,

    @DecimalMin(value = "0.01", message = "Return amount must be greater than zero")
    BigDecimal returnAmount,

    @DecimalMin(value = "0.01", message = "Agreed return amount must be greater than zero")
    BigDecimal agreedReturnAmount,

    @Size(max = 500, message = "Amount adjustment reason cannot exceed 500 characters")
    String amountAdjustmentReason,

    @DecimalMin(value = "0.00", message = "Immediate refund amount cannot be negative")
    BigDecimal immediateRefundAmount,

    PaymentMethod refundPaymentMethod,
    FundType refundFundType,
    OffsetDateTime refundDate,

    @Size(max = 100, message = "Reference number cannot exceed 100 characters")
    String refundReferenceNumber,

    @Size(max = 500, message = "Refund notes cannot exceed 500 characters")
    String refundNotes,

    @Size(max = 100, message = "Idempotency key cannot exceed 100 characters")
    String refundIdempotencyKey

) {
    public SalesReturnRequest(
        String reason,
        String notes,
        List<SalesReturnProductRequest> products
    ) {
        this(reason, notes, products, null, null, null, null, null, null, null, null, null, null);
    }
}
