package com.autoparts.erp.purchase.returns.service;

import com.autoparts.erp.purchase.returns.dto.PurchaseReturnRequest;
import com.autoparts.erp.purchase.returns.dto.PurchaseReturnResponse;
import com.autoparts.erp.purchase.returns.dto.SupplierCreditApplicationRequest;
import com.autoparts.erp.purchase.returns.dto.SupplierCreditResponse;
import com.autoparts.erp.purchase.returns.dto.SupplierRefundRequest;

import java.util.UUID;
import java.util.List;

public interface PurchaseReturnService {

    PurchaseReturnResponse createReturn(
        UUID purchaseUuid,
        PurchaseReturnRequest request
    );

    PurchaseReturnResponse findReturnByUuid(UUID returnUuid);

    PurchaseReturnResponse setReturnAmount(UUID returnUuid, java.math.BigDecimal amount);

    default List<com.autoparts.erp.purchase.returns.dto.SupplierRefundResponse> getRefundHistory(UUID returnUuid) {
        return List.of();
    }

    List<PurchaseReturnResponse> findReturnsByPurchaseUuid(UUID purchaseUuid);

    com.autoparts.erp.common.dto.PageResponse<PurchaseReturnResponse> findReturnsPaged(
        String search,
        String creditStatus,
        java.time.LocalDate fromDate,
        java.time.LocalDate toDate,
        int page,
        int size
    );

    SupplierCreditResponse recordRefund(
        UUID creditUuid,
        SupplierRefundRequest request
    );

    SupplierCreditResponse applyCredit(
        UUID creditUuid,
        SupplierCreditApplicationRequest request
    );
}