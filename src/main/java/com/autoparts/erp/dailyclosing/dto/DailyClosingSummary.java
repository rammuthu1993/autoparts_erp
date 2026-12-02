
package com.autoparts.erp.dailyclosing.dto;

import java.math.BigDecimal;

public record DailyClosingSummary(

    // Sales
    Long salesCount,
    BigDecimal salesTotal,
    BigDecimal salesPaidTotal,
    BigDecimal salesBalanceTotal,

    // Sales payment collections
    BigDecimal salesCashTotal,
    BigDecimal salesUpiTotal,
    BigDecimal salesCardTotal,
    BigDecimal salesBankTotal,
    BigDecimal salesCreditTotal,

    // Sales returns
    Long salesReturnCount,
    BigDecimal salesReturnTotal,

    // Sales refunds
    BigDecimal salesRefundTotal,
    BigDecimal salesRefundCashTotal,
    BigDecimal salesRefundUpiTotal,
    BigDecimal salesRefundCardTotal,
    BigDecimal salesRefundBankTotal,
    BigDecimal salesRefundCreditTotal,

    // Purchases
    Long purchaseCount,
    BigDecimal purchaseTotal,

    // Purchase payments
    BigDecimal purchaseCashTotal,
    BigDecimal purchaseUpiTotal,
    BigDecimal purchaseCardTotal,
    BigDecimal purchaseBankTotal,

    // Expenses
    Long expenseCount,
    BigDecimal expenseTotal,

    BigDecimal expenseCashTotal,
    BigDecimal expenseUpiTotal,
    BigDecimal expenseCardTotal,
    BigDecimal expenseBankTotal,

    // Cash register (combined)
    Long registerCount,

    BigDecimal cashOpeningTotal,
    BigDecimal cashInTotal,
    BigDecimal cashOutTotal,
    BigDecimal cashExpectedTotal,
    BigDecimal cashActualTotal,
    BigDecimal cashDifferenceTotal,

    // Petty Cash fund
    BigDecimal pettyCashOpeningTotal,
    BigDecimal pettyCashInTotal,
    BigDecimal pettyCashOutTotal,
    BigDecimal pettyCashExpectedTotal,
    BigDecimal pettyCashActualTotal,
    BigDecimal pettyCashDifferenceTotal,

    // Account fund
    BigDecimal accountOpeningTotal,
    BigDecimal accountInTotal,
    BigDecimal accountOutTotal,
    BigDecimal accountExpectedTotal,
    BigDecimal accountActualTotal,
    BigDecimal accountDifferenceTotal,

    // Internal fund transfers
    BigDecimal fundTransferTotal
) {
    public DailyClosingSummary(
        Long salesCount,
        BigDecimal salesTotal,
        BigDecimal salesPaidTotal,
        BigDecimal salesBalanceTotal,
        BigDecimal salesCashTotal,
        BigDecimal salesUpiTotal,
        BigDecimal salesCardTotal,
        BigDecimal salesBankTotal,
        BigDecimal salesCreditTotal,
        Long salesReturnCount,
        BigDecimal salesReturnTotal,
        BigDecimal salesRefundTotal,
        BigDecimal salesRefundCashTotal,
        BigDecimal salesRefundUpiTotal,
        BigDecimal salesRefundCardTotal,
        BigDecimal salesRefundBankTotal,
        BigDecimal salesRefundCreditTotal,
        Long purchaseCount,
        BigDecimal purchaseTotal,
        BigDecimal purchaseCashTotal,
        BigDecimal purchaseUpiTotal,
        BigDecimal purchaseCardTotal,
        BigDecimal purchaseBankTotal,
        Long expenseCount,
        BigDecimal expenseTotal,
        BigDecimal expenseCashTotal,
        BigDecimal expenseUpiTotal,
        BigDecimal expenseCardTotal,
        BigDecimal expenseBankTotal,
        Long registerCount,
        BigDecimal cashOpeningTotal,
        BigDecimal cashInTotal,
        BigDecimal cashOutTotal,
        BigDecimal cashExpectedTotal,
        BigDecimal cashActualTotal,
        BigDecimal cashDifferenceTotal
    ) {
        this(
            salesCount, salesTotal, salesPaidTotal, salesBalanceTotal,
            salesCashTotal, salesUpiTotal, salesCardTotal, salesBankTotal, salesCreditTotal,
            salesReturnCount, salesReturnTotal,
            salesRefundTotal, salesRefundCashTotal, salesRefundUpiTotal, salesRefundCardTotal, salesRefundBankTotal, salesRefundCreditTotal,
            purchaseCount, purchaseTotal,
            purchaseCashTotal, purchaseUpiTotal, purchaseCardTotal, purchaseBankTotal,
            expenseCount, expenseTotal,
            expenseCashTotal, expenseUpiTotal, expenseCardTotal, expenseBankTotal,
            registerCount,
            cashOpeningTotal, cashInTotal, cashOutTotal, cashExpectedTotal, cashActualTotal, cashDifferenceTotal,
            cashOpeningTotal, cashInTotal, cashOutTotal, cashExpectedTotal, cashActualTotal, cashDifferenceTotal,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO
        );
    }
}
