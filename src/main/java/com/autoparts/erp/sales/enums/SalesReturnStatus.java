package com.autoparts.erp.sales.enums;

/**
 * Return status values for both return documents and invoice-level summaries.
 */
public enum SalesReturnStatus {
    ACCEPTED,
    RETURN_AMOUNT_PENDING,
    RETURN_AMOUNT_SET,
    PARTIALLY_REFUNDED,
    REFUNDED,
    NO_RETURNS,
    PARTIALLY_RETURNED,
    FULLY_RETURNED
}
