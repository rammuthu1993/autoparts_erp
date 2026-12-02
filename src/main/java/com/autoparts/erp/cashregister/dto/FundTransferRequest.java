package com.autoparts.erp.cashregister.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.FundType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FundTransferRequest(
    @NotNull(message = "Source fund is required")
    FundType fromFundType,

    @NotNull(message = "Destination fund is required")
    FundType toFundType,

    @NotNull(message = "Transfer amount is required")
    @DecimalMin(value = "0.01", message = "Transfer amount must be greater than zero")
    BigDecimal amount,

    @Size(max = 100, message = "Reference number must not exceed 100 characters")
    String referenceNumber,

    @Size(max = 500, message = "Description must not exceed 500 characters")
    String description,

    UUID idempotencyKey
) {
    public FundTransferRequest(
        FundType fromFundType,
        FundType toFundType,
        BigDecimal amount,
        String referenceNumber,
        String description
    ) {
        this(fromFundType, toFundType, amount, referenceNumber, description, null);
    }
}
