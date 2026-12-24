package com.autoparts.erp.finance.debt.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class PersonalDebtDtos {
    private PersonalDebtDtos() {}

    public record CreateDebtRequest(
            @NotBlank @Size(max = 150) String personName,
            @Size(max = 30) String phone,
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            Instant givenAt,
            @Size(max = 500) String notes,
            @Size(max = 20) String fundType
    ) {}

    public record UpdateDebtRequest(
            @NotBlank @Size(max = 150) String personName,
            @Size(max = 30) String phone,
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            Instant givenAt,
            @Size(max = 500) String notes,
            @Size(max = 20) String fundType
    ) {}

    public record UpdateStatusRequest(
            @NotBlank @Size(max = 20) String status,
            Instant receivedAt
    ) {}

    public record DebtResponse(
            UUID uuid,
            String referenceNumber,
            String personName,
            String phone,
            BigDecimal amount,
            Instant givenAt,
            String status,
            Instant receivedAt,
            String notes,
            String fundType,
            String createdBy,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record DebtSummary(
            long pendingCount,
            long receivedCount,
            BigDecimal totalPendingAmount,
            BigDecimal totalReceivedAmount,
            BigDecimal totalGivenAmount
    ) {}
}
