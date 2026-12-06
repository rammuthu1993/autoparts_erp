package com.autoparts.erp.cashregister.dto;

import com.autoparts.erp.cashregister.enums.FundType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ReconciledOpenSessionRequest(
        @NotNull(message = "Actual opening balance is required.")
        @DecimalMin(value = "0.00", message = "Opening balance cannot be negative.")
        BigDecimal openingBalance,

        @Size(max = 500, message = "Opening notes must not exceed 500 characters.")
        String openingNotes,

        FundType fundType,
        LocalDate businessDate,

        @Size(max = 64)
        String reasonCode,

        @Size(max = 1000)
        String explanation,

        UUID linkedExpenseUuid,
        UUID linkedMovementUuid
) {
}
