package com.autoparts.erp.reports.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DashboardSummaryResponse(

        LocalDate fromDate,

        LocalDate toDate,

        SalesSummary sales,

        PurchaseSummary purchases,

        ExpenseSummary expenses,

        FundSummary funds

) {

    public DashboardSummaryResponse(
            LocalDate fromDate,
            LocalDate toDate,
            SalesSummary sales,
            PurchaseSummary purchases,
            ExpenseSummary expenses) {
        this(fromDate, toDate, sales, purchases, expenses, null);
    }

    public record FundBreakdown(
            BigDecimal currentBalance,
            BigDecimal openingBalance,
            BigDecimal totalIn,
            BigDecimal totalOut,
            BigDecimal salesIn,
            BigDecimal purchaseOut,
            BigDecimal expenseOut,
            BigDecimal refundOut,
            BigDecimal manualIn,
            BigDecimal manualOut,
            BigDecimal transferIn,
            BigDecimal transferOut,
            boolean sessionOpen
    ) {}

    public record FundSummary(
            FundBreakdown pettyCash,
            FundBreakdown account,
            BigDecimal combinedBalance,
            BigDecimal totalTransfers
    ) {}

    public record SalesSummary(

            long invoiceCount,

            long outstandingInvoiceCount,

            BigDecimal invoiceTotal,

            BigDecimal invoicePaidAmount,

            BigDecimal invoiceOutstandingAmount,

            BigDecimal collectionTotal,

            BigDecimal refundTotal,

            BigDecimal netCollectionTotal,

            BigDecimal cashCollections,

            BigDecimal upiCollections,

            BigDecimal cardCollections,

            BigDecimal bankCollections,

            BigDecimal creditCollections

    ) {}

    public record PurchaseSummary(

            long purchaseCount,

            BigDecimal purchaseTotal,

            BigDecimal purchaseReturnTotal,

            BigDecimal netPurchaseTotal,

            BigDecimal paymentTotal,

            BigDecimal cashPayments,

            BigDecimal upiPayments,

            BigDecimal cardPayments,

            BigDecimal bankPayments

    ) {}

    public record ExpenseSummary(

            long expenseCount,

            BigDecimal expenseTotal,

            BigDecimal cashExpenses,

            BigDecimal upiExpenses,

            BigDecimal cardExpenses,

            BigDecimal bankExpenses

    ) {}
}