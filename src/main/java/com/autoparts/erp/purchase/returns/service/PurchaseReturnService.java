package com.autoparts.erp.purchase.returns.service;

import com.autoparts.erp.purchase.returns.dto.PurchaseReturnRequest;
import com.autoparts.erp.purchase.returns.dto.PurchaseReturnResponse;
import com.autoparts.erp.purchase.returns.dto.SupplierCreditApplicationRequest;
import com.autoparts.erp.purchase.returns.dto.SupplierCreditResponse;
import com.autoparts.erp.purchase.returns.dto.SupplierRefundRequest;

import java.util.UUID;
import java.util.List;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.purchase.returns.dto.SupplierRefundResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
public interface PurchaseReturnService {

    PurchaseReturnResponse createReturn(
        UUID purchaseUuid,
        PurchaseReturnRequest request
    );

    PurchaseReturnResponse findReturnByUuid(UUID returnUuid);

    PurchaseReturnResponse setReturnAmount(UUID returnUuid, BigDecimal amount);

    default List<SupplierRefundResponse> getRefundHistory(UUID returnUuid) {
        return List.of();
    }

    List<PurchaseReturnResponse> findReturnsByPurchaseUuid(UUID purchaseUuid);

    PageResponse<PurchaseReturnResponse> findReturnsPaged(
        String search,
        String creditStatus,
        LocalDate fromDate,
        LocalDate toDate,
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