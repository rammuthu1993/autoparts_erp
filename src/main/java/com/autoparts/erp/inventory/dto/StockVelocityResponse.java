package com.autoparts.erp.inventory.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record StockVelocityResponse(
        LocalDate fromDate,
        LocalDate toDate,
        LocalDate previousFromDate,
        LocalDate previousToDate,
        long periodDays,
        OffsetDateTime generatedAt,
        String classificationRules,
        VelocitySummary summary,
        List<ProductVelocityItem> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public record VelocitySummary(
            long totalProductsAnalysed,
            BigDecimal totalUnitsSold,
            BigDecimal totalSalesRevenue,
            long fastMovingCount,
            long mediumMovingCount,
            long slowMovingCount,
            long nonMovingCount,
            long newProductCount,
            long lowStockCount,
            long outOfStockCount,
            long reorderRequiredCount
    ) {}

    public record ProductVelocityItem(
            UUID productUuid,
            String productCode,
            String partNo,
            String barcode,
            String productName,
            UUID categoryUuid,
            String categoryName,
            UUID brandUuid,
            String brandName,
            String unit,
            boolean active,
            BigDecimal sellingPrice,
            BigDecimal purchasePrice,
            BigDecimal availableStock,
            BigDecimal minimumStock,
            BigDecimal unitsSold,
            BigDecimal salesRevenue,
            BigDecimal averageDailyDemand,
            long daysWithSales,
            BigDecimal previousUnitsSold,
            BigDecimal demandDifference,
            BigDecimal demandGrowthPercent,
            String demandDirection,
            BigDecimal daysOfStockCover,
            LocalDate estimatedStockOutDate,
            String movementType,
            String stockStatus,
            boolean reorderRequired,
            Integer supplierLeadTimeDays,
            BigDecimal safetyStock,
            BigDecimal reorderPoint,
            BigDecimal confirmedIncomingStock,
            BigDecimal suggestedPurchaseQuantity,
            UUID preferredSupplierUuid,
            String preferredSupplierName,
            long supplierCount,
            BigDecimal purchaseReceipts,
            BigDecimal salesDeductions,
            BigDecimal salesReturns,
            BigDecimal purchaseReturns,
            BigDecimal positiveAdjustments,
            BigDecimal negativeAdjustments,
            LocalDate lastSaleDate,
            LocalDate createdDate
    ) {}

    public record MonthlySalesPoint(
            LocalDate monthStart,
            BigDecimal netUnitsSold,
            BigDecimal netRevenue
    ) {}

    public record ProductVelocityDetailResponse(
            LocalDate fromDate,
            LocalDate toDate,
            ProductVelocityItem item,
            List<MonthlySalesPoint> monthlyTrend
    ) {}

    public record SupplierPurchaseHistoryItem(
            UUID purchaseUuid,
            String purchaseNumber,
            String supplierInvoiceNo,
            LocalDate purchaseDate,
            OffsetDateTime receivedAt,
            String purchaseStatus,
            UUID supplierUuid,
            String supplierName,
            BigDecimal quantityOrdered,
            BigDecimal quantityReceived,
            BigDecimal returnedQuantity,
            BigDecimal netReceivedQuantity,
            BigDecimal baseUnitRate,
            BigDecimal discountAmount,
            BigDecimal discountAdjustedUnitRate,
            BigDecimal taxPercent,
            BigDecimal taxAmount,
            BigDecimal taxAmountPerUnit,
            BigDecimal taxInclusiveUnitRate,
            BigDecimal lineTotal
    ) {}

    public record SupplierPriceComparison(
            UUID supplierUuid,
            String supplierName,
            String supplierCode,
            LocalDate latestPurchaseDate,
            LocalDate latestReceivedDate,
            String lastPurchaseReference,
            String lastSupplierInvoiceNo,
            BigDecimal latestUnitRateExclTax,
            BigDecimal latestUnitRateInclTax,
            BigDecimal previousUnitRateExclTax,
            BigDecimal previousUnitRateInclTax,
            BigDecimal latestReceivedQuantity,
            BigDecimal lowestHistoricalRateExclTax,
            BigDecimal highestHistoricalRateExclTax,
            BigDecimal weightedAverageRateExclTax,
            BigDecimal lowestHistoricalRateInclTax,
            BigDecimal highestHistoricalRateInclTax,
            BigDecimal weightedAverageRateInclTax,
            BigDecimal totalPurchasedQuantity,
            BigDecimal totalReceivedQuantity,
            BigDecimal totalReturnedQuantity,
            BigDecimal totalNetQuantity,
            long transactionCount,
            BigDecimal totalPurchaseValueExclTax,
            BigDecimal totalPurchaseValueInclTax,
            boolean lowestHistoricalRate,
            boolean mostRecentSupplier,
            boolean highestHistoricalRate,
            boolean significantPriceIncrease
    ) {}

    public record PurchasePriceTrendPoint(
            LocalDate purchaseDate,
            UUID supplierUuid,
            String supplierName,
            String purchaseNumber,
            BigDecimal quantity,
            BigDecimal netQuantity,
            BigDecimal unitRateExclTax,
            BigDecimal unitRateInclTax,
            BigDecimal overallWeightedAvgExclTax
    ) {}

    public record ProcurementInsights(
            String lastPurchaseSupplier,
            LocalDate lastPurchaseDate,
            BigDecimal lastPurchaseRateExclTax,
            BigDecimal lastPurchaseRateInclTax,
            BigDecimal lastReceivedQuantity,
            BigDecimal historicalWeightedAvgExclTax,
            BigDecimal lowestHistoricalRateExclTax,
            BigDecimal highestHistoricalRateExclTax,
            String lowestHistoricalSupplier,
            long lifetimeSupplierCount,
            long purchaseFrequencyCount,
            String costTrendDirection,
            BigDecimal estimatedGrossMarginPercent,
            String dataLimitationNote,
            long periodSupplierCount,
            BigDecimal totalOrderedQuantity,
            BigDecimal totalReceivedQuantity,
            BigDecimal totalReturnedQuantity,
            BigDecimal netRetainedQuantity,
            long purchaseTransactionCount,
            BigDecimal previousPurchaseRateExclTax,
            BigDecimal previousPurchaseRateInclTax,
            BigDecimal priceChangePercent,
            BigDecimal averageReceivedQuantity,
            BigDecimal returnPercentage
    ) {
        public ProcurementInsights(
                String lastPurchaseSupplier,
                LocalDate lastPurchaseDate,
                BigDecimal lastPurchaseRateExclTax,
                BigDecimal lastPurchaseRateInclTax,
                BigDecimal lastReceivedQuantity,
                BigDecimal historicalWeightedAvgExclTax,
                BigDecimal lowestHistoricalRateExclTax,
                BigDecimal highestHistoricalRateExclTax,
                String lowestHistoricalSupplier,
                long lifetimeSupplierCount,
                long purchaseFrequencyCount,
                String costTrendDirection,
                BigDecimal estimatedGrossMarginPercent,
                String dataLimitationNote
        ) {
            this(lastPurchaseSupplier, lastPurchaseDate, lastPurchaseRateExclTax,
                    lastPurchaseRateInclTax, lastReceivedQuantity, historicalWeightedAvgExclTax,
                    lowestHistoricalRateExclTax, highestHistoricalRateExclTax,
                    lowestHistoricalSupplier, lifetimeSupplierCount, purchaseFrequencyCount,
                    costTrendDirection, estimatedGrossMarginPercent, dataLimitationNote,
                    0L, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    0L, null, null, null, null, null);
        }
    }

    public record ProductProcurementResponse(
            UUID productUuid,
            LocalDate fromDate,
            LocalDate toDate,
            ProcurementInsights insights,
            List<SupplierPriceComparison> supplierComparisons,
            List<PurchasePriceTrendPoint> priceTrend,
            List<SupplierPurchaseHistoryItem> history,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}

    public record SupplierProductMatrixItem(
            UUID productUuid,
            String productCode,
            String partNo,
            String productName,
            String brandName,
            String categoryName,
            String unit,
            BigDecimal availableStock,
            UUID supplierUuid,
            String supplierName,
            String supplierCode,
            String supplierPhone,
            long transactionCount,
            BigDecimal totalPurchasedQuantity,
            BigDecimal totalReturnedQuantity,
            BigDecimal totalNetQuantity,
            BigDecimal totalPurchaseValueExclTax,
            LocalDate lastPurchaseDate,
            String lastPurchaseReference,
            BigDecimal lastUnitRateExclTax,
            BigDecimal lastUnitRateInclTax,
            BigDecimal previousUnitRateExclTax,
            BigDecimal previousUnitRateInclTax,
            BigDecimal weightedAvgRateExclTax,
            BigDecimal weightedAvgRateInclTax,
            BigDecimal minRateExclTax,
            BigDecimal maxRateExclTax,
            boolean lowestForProduct,
            boolean mostRecentForProduct,
            long productSupplierCount
    ) {}

    public record SupplierProductMatrixResponse(
            LocalDate fromDate,
            LocalDate toDate,
            List<SupplierProductMatrixItem> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}
}
