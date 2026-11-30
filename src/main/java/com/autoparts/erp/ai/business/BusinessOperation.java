package com.autoparts.erp.ai.business;

/**
 * Allow-listed, read-only ERP operations available to the AI assistant.
 *
 * <p>Every operation must have an explicit permission mapping and a fixed SQL
 * implementation in {@link ErpBusinessToolService}. Never add user-provided
 * SQL or table names to this catalog.</p>
 */
public enum BusinessOperation {
    PRODUCT_SEARCH,
    STOCK_LOOKUP,
    PRODUCT_COUNT,
    CATEGORY_LIST,
    BRAND_LIST,
    LOW_STOCK,
    STOCK_VALUATION,
    INVENTORY_MOVEMENTS,

    SALES_SUMMARY,
    SALES_INVOICE_SEARCH,
    SALES_TOP_PRODUCTS,
    SALES_PAYMENT_BREAKDOWN,

    PURCHASE_SUMMARY,
    PURCHASE_SEARCH,
    PURCHASE_PAYMENT_SUMMARY,

    CUSTOMER_SEARCH,
    CUSTOMER_COUNT,
    CUSTOMER_BALANCES,
    CUSTOMER_LEDGER,

    SUPPLIER_SEARCH,
    SUPPLIER_COUNT,
    SUPPLIER_LEDGER,

    EXPENSE_SUMMARY,
    EXPENSE_CATEGORY_LIST,
    SALES_LEDGER,
    PURCHASE_LEDGER,
    SALES_RETURN_SUMMARY,
    SALES_REFUND_SUMMARY,
    SALES_CANCELLATION_SUMMARY,
    PURCHASE_RETURN_SUMMARY,
    SUPPLIER_CREDIT_SUMMARY,

    CASH_SESSION_STATUS,
    CASH_SESSION_SUMMARY,
    DAILY_CLOSING_SUMMARY,
    TAX_RATE_LIST,
    ROLE_LIST,
    PERMISSION_LIST,
    SETTINGS_SUMMARY,
    REPORTS_OVERVIEW,
    AUDIT_SEARCH,

    UNSUPPORTED
}
