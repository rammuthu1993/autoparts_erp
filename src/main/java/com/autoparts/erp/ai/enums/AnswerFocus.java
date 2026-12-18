package com.autoparts.erp.ai.enums;

/**
 * Deterministic focus categories representing the exact information requested
 * by the user in an initial or follow-up ERP question.
 */
public enum AnswerFocus {
    // Products and Inventory
    AVAILABLE_QUANTITY,
    TOTAL_QUANTITY,
    QUARANTINE_QUANTITY,
    SCRAP_QUANTITY,
    MINIMUM_STOCK,
    PURCHASE_PRICE,
    SELLING_PRICE,
    PRODUCT_CODE,
    PART_NUMBER,
    BRAND,
    CATEGORY,
    PRODUCT_DETAILS,
    STOCK_STATUS,
    STOCK_COMPARISON,

    // Sales
    TOTAL_SALES,
    SALES_QUANTITY,
    SALES_AMOUNT,
    SALES_DATE,
    SALES_STATUS,
    CUSTOMER_DETAILS,
    SALES_DETAILS,
    PROFIT,
    TAX_AMOUNT,

    // Purchases
    PURCHASE_AMOUNT,
    PURCHASE_QUANTITY,
    PURCHASE_DATE,
    PURCHASE_STATUS,
    SUPPLIER_DETAILS,
    PURCHASE_DETAILS,

    // Customers and Suppliers
    CONTACT_DETAILS,
    OUTSTANDING_BALANCE,
    TOTAL_TRANSACTIONS,
    PAYMENT_HISTORY,

    // General
    ENTITY_DETAILS,
    STATUS,
    COUNT,
    SUMMARY,
    COMPARISON,
    COMPLETE_DETAILS
}
