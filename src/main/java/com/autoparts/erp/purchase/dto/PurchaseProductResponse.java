package com.autoparts.erp.purchase.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record PurchaseProductResponse(
    UUID uuid,
    Long productId,
    String productCode,
    String partNo,
    String productName,
    BigDecimal quantity,
    BigDecimal returnedQuantity,
    BigDecimal remainingQuantity,
    BigDecimal purchasePrice,
    BigDecimal mrp,
    BigDecimal purchasePercentage,
    BigDecimal salesPercentage,
    BigDecimal discountAmount,
    BigDecimal taxPercent,
    BigDecimal taxAmount,
    BigDecimal lineTotal
) {
    public PurchaseProductResponse(
        UUID uuid,
        Long productId,
        String productCode,
        String partNo,
        String productName,
        BigDecimal quantity,
        BigDecimal returnedQuantity,
        BigDecimal remainingQuantity,
        BigDecimal purchasePrice,
        BigDecimal discountAmount,
        BigDecimal taxPercent,
        BigDecimal taxAmount,
        BigDecimal lineTotal
    ) {
        this(uuid, productId, productCode, partNo, productName, quantity, returnedQuantity, remainingQuantity,
            purchasePrice, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, discountAmount, taxPercent, taxAmount, lineTotal);
    }
    public PurchaseProductResponse(
        UUID uuid,
        Long productId,
        String productCode,
        String partNo,
        String productName,
        BigDecimal quantity,
        BigDecimal purchasePrice,
        BigDecimal discountAmount,
        BigDecimal taxPercent,
        BigDecimal taxAmount,
        BigDecimal lineTotal
    ) {
        this(uuid, productId, productCode, partNo, productName, quantity,
            BigDecimal.ZERO, quantity, purchasePrice, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, discountAmount, taxPercent, taxAmount, lineTotal);
    }
}
