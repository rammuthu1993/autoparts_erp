package com.autoparts.erp.product.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.LocalDate;
import java.util.UUID;

public record ProductResponse(
        Long id,
        UUID uuid,
        String productCode,
        String partNo,
        String name,
        String description,
        Long categoryId,
        String categoryName,
        Long brandId,
        String brandName,
        BigDecimal purchasePrice,
        BigDecimal sellingPrice,
        BigDecimal purchasePercentage,
        BigDecimal salesPercentage,
        int qty,
        BigDecimal minimumStock,
        String unit,
        String barcode,
        String barcodeType,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        UUID taxRateUuid,
        String taxName,
        String hsnCode,
        BigDecimal gstRate,
        BigDecimal cgstRate,
        BigDecimal sgstRate,
        BigDecimal igstRate,
        LocalDate taxEffectiveFrom,
        LocalDate taxEffectiveTo
) {
    public ProductResponse(
            Long id,
            UUID uuid,
            String productCode,
            String partNo,
            String name,
            String description,
            Long categoryId,
            String categoryName,
            Long brandId,
            String brandName,
            BigDecimal purchasePrice,
            BigDecimal sellingPrice,
            BigDecimal purchasePercentage,
            BigDecimal salesPercentage,
            BigDecimal minimumStock,
            String unit,
            String barcode,
            String barcodeType,
            boolean active,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            UUID taxRateUuid,
            String taxName,
            String hsnCode,
            BigDecimal gstRate,
            BigDecimal cgstRate,
            BigDecimal sgstRate,
            BigDecimal igstRate,
            LocalDate taxEffectiveFrom,
            LocalDate taxEffectiveTo
    ) {
        this(id, uuid, productCode, partNo, name, description, categoryId, categoryName,
                brandId, brandName, purchasePrice, sellingPrice, purchasePercentage, salesPercentage,
                0, minimumStock, unit, barcode, barcodeType, active, createdAt, updatedAt,
                taxRateUuid, taxName, hsnCode, gstRate, cgstRate, sgstRate, igstRate,
                taxEffectiveFrom, taxEffectiveTo);
    }
}
