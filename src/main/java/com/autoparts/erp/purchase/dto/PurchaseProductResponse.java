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
) {}
