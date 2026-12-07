package com.autoparts.erp.purchase.returns.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record SetPurchaseReturnAmountRequest(
    @NotNull(message = "Return amount is required")
    @DecimalMin(value = "0.01", message = "Return amount must be greater than zero")
    BigDecimal amount
) {}
