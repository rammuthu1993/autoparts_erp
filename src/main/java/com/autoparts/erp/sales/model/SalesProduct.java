package com.autoparts.erp.sales.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record SalesProduct(
    Long id,
    UUID uuid,
    Long saleId,
    Long productId,
    UUID productUuid,
    String productCode,
    String partNo,
    String productName,
    BigDecimal quantity,
    String unit,
    BigDecimal unitPrice,
    BigDecimal discountAmount,
    BigDecimal taxableAmount,
    String hsnCode,
    BigDecimal gstRate,
    BigDecimal cgstRate,
    BigDecimal sgstRate,
    BigDecimal igstRate,
    BigDecimal cgstAmount,
    BigDecimal sgstAmount,
    BigDecimal igstAmount,
    BigDecimal totalTaxAmount,
    BigDecimal lineTotal,
    OffsetDateTime createdAt
) {
    public SalesProduct(
        Long id,
        UUID uuid,
        Long saleId,
        Long productId,
        UUID productUuid,
        String productCode,
        String productName,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        BigDecimal discountAmount,
        BigDecimal taxableAmount,
        String hsnCode,
        BigDecimal gstRate,
        BigDecimal cgstRate,
        BigDecimal sgstRate,
        BigDecimal igstRate,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        BigDecimal totalTaxAmount,
        BigDecimal lineTotal,
        OffsetDateTime createdAt
    ) {
        this(
            id, uuid, saleId, productId, productUuid, productCode, null, productName,
            quantity, unit, unitPrice, discountAmount, taxableAmount, hsnCode,
            gstRate, cgstRate, sgstRate, igstRate, cgstAmount, sgstAmount, igstAmount,
            totalTaxAmount, lineTotal, createdAt
        );
    }
}