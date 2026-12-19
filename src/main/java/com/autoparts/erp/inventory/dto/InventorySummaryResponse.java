package com.autoparts.erp.inventory.dto;

import java.math.BigDecimal;

public record InventorySummaryResponse(
    long totalActiveProducts,
    long inStockProducts,
    long lowStockProducts,
    long outOfStockProducts,
    BigDecimal totalPurchaseValue
) {}
