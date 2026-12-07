package com.autoparts.erp.sales.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record SetSalesReturnAmountRequest(
    @NotNull(message = "Return amount is required")
    @DecimalMin(value = "0.01", message = "Return amount must be greater than zero")
    BigDecimal amount
) {}
