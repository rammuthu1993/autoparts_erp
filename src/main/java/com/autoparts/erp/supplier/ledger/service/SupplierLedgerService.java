package com.autoparts.erp.supplier.ledger.service;

import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.supplier.ledger.dto.SupplierLedgerResponse;

import java.time.LocalDate;
import java.util.UUID;

public interface SupplierLedgerService {

    SupplierLedgerResponse getSupplierLedger(
            UUID supplierUuid,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size
    );

    default SupplierLedgerResponse getSupplierLedger(
            UUID supplierUuid,
            LocalDate fromDate,
            LocalDate toDate,
            FundType fundType,
            int page,
            int size
    ) {
        return getSupplierLedger(supplierUuid, fromDate, toDate, page, size);
    }
}