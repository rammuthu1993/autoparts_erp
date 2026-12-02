package com.autoparts.erp.expense.management.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.FundType;

public record Expense(
    Long id,
    UUID uuid,
    Long categoryId,
    String categoryName,
    LocalDate expenseDate,
    String title,
    String description,
    BigDecimal amount,
    ExpensePaymentMethod paymentMethod,
    FundType fundType,
    String referenceNumber,
    String notes,
    ExpenseStatus status,
    Long createdBy,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    OffsetDateTime cancelledAt
) {
    public Expense(
        Long id,
        UUID uuid,
        Long categoryId,
        String categoryName,
        LocalDate expenseDate,
        String title,
        String description,
        BigDecimal amount,
        ExpensePaymentMethod paymentMethod,
        String referenceNumber,
        String notes,
        ExpenseStatus status,
        Long createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime cancelledAt
    ) {
        this(
            id, uuid, categoryId, categoryName, expenseDate, title, description,
            amount, paymentMethod, null, referenceNumber, notes, status,
            createdBy, createdAt, updatedAt, cancelledAt
        );
    }
}