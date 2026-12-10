
package com.autoparts.erp.purchase.model;

import java.math.BigDecimal;
import java.util.UUID;

public record PurchaseProduct(
    Long id,
    UUID uuid,
    Long productId,
    String productCode,
    String partNo,
    String productName,
    BigDecimal quantity,
    BigDecimal purchasePrice,
    BigDecimal mrp,
    BigDecimal purchasePercentage,
    BigDecimal salesPercentage,
    BigDecimal discountAmount,
    BigDecimal taxPercent,
    BigDecimal taxAmount,
    BigDecimal lineTotal
) {
    public PurchaseProduct(
        Long id,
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
        this(id, uuid, productId, productCode, partNo, productName, quantity,
            purchasePrice, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, discountAmount, taxPercent, taxAmount, lineTotal);
    }
}
