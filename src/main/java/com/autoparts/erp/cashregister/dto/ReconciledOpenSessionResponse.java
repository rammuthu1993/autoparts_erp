package com.autoparts.erp.cashregister.dto;

public record ReconciledOpenSessionResponse(
        boolean opened,
        boolean approvalRequired,
        CashSessionResponse session,
        CashOpeningReconciliationResponse reconciliation
) {
}
