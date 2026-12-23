package com.autoparts.erp.sales.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

public record SalesProductResponse(
    UUID uuid,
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
    BigDecimal lineTotal
) {
    public SalesProductResponse(
        UUID uuid,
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
        BigDecimal lineTotal
    ) {
        this(
            uuid, productUuid, productCode, null, productName,
            quantity, unit, unitPrice, discountAmount, taxableAmount, hsnCode,
            gstRate, cgstRate, sgstRate, igstRate, cgstAmount, sgstAmount, igstAmount,
            totalTaxAmount, lineTotal
        );
    }

    @JsonProperty("salesPercentage")
    public BigDecimal salesPercentage() {
        if (quantity == null || unitPrice == null || discountAmount == null
                || quantity.compareTo(BigDecimal.ZERO) <= 0
                || unitPrice.compareTo(BigDecimal.ZERO) <= 0
                || discountAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal gross = quantity.multiply(unitPrice);
        if (gross.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return discountAmount
                .multiply(BigDecimal.valueOf(100))
                .divide(gross, 2, RoundingMode.HALF_UP);
    }
}