package com.autoparts.erp.reports.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record BusinessTrendResponse(
        LocalDate fromDate,
        LocalDate toDate,
        String groupBy,
        List<TrendPoint> points) {
    public record TrendPoint(
            LocalDate periodStart,
            long invoiceCount,
            BigDecimal salesRevenue,
            BigDecimal collections,
            BigDecimal refunds,
            long purchaseCount,
            BigDecimal purchaseValue,
            BigDecimal purchaseReturns,
            BigDecimal netPurchaseValue,
            BigDecimal supplierPayments,
            BigDecimal expenses) {
        public TrendPoint(
                LocalDate periodStart,
                long invoiceCount,
                BigDecimal salesRevenue,
                BigDecimal collections,
                BigDecimal refunds,
                long purchaseCount,
                BigDecimal purchaseValue,
                BigDecimal supplierPayments,
                BigDecimal expenses) {
            this(periodStart, invoiceCount, salesRevenue, collections, refunds,
                    purchaseCount, purchaseValue, BigDecimal.ZERO, purchaseValue,
                    supplierPayments, expenses);
        }
    }
}
