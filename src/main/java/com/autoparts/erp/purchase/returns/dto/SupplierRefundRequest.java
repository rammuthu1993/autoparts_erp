package com.autoparts.erp.purchase.returns.dto;

import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.purchase.returns.enums.SupplierRefundPaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record SupplierRefundRequest(

    @NotNull(message = "Payment method is required")
    SupplierRefundPaymentMethod paymentMethod,

    FundType fundType,

    @NotNull(message = "Refund amount is required")
    @DecimalMin(value = "0.01", message = "Refund amount must be greater than zero")
    BigDecimal amount,

    OffsetDateTime refundDate,

    @Size(max = 100, message = "Reference number cannot exceed 100 characters")
    String referenceNumber,

    @Size(max = 500, message = "Notes cannot exceed 500 characters")
    String notes,

    @Size(max = 100, message = "Idempotency key cannot exceed 100 characters")
    String idempotencyKey

) {
    public SupplierRefundRequest(
        SupplierRefundPaymentMethod paymentMethod,
        BigDecimal amount,
        String referenceNumber,
        String notes
    ) {
        this(paymentMethod, null, amount, null, referenceNumber, notes, null);
    }

    public SupplierRefundRequest(
        SupplierRefundPaymentMethod paymentMethod,
        FundType fundType,
        BigDecimal amount,
        String referenceNumber,
        String notes
    ) {
        this(paymentMethod, fundType, amount, null, referenceNumber, notes, null);
    }
}
