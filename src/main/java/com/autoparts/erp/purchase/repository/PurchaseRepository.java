
package com.autoparts.erp.purchase.repository;

import com.autoparts.erp.purchase.model.Purchase;
import com.autoparts.erp.purchase.model.PurchaseProduct;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseRepository {

    boolean supplierExistsAndActive(Long supplierId);

    boolean productExistsAndActive(Long productId);

    boolean existsBySupplierInvoiceNo(
        Long supplierId,
        String invoiceNo
    );

    String nextPurchaseNumber();

    Purchase createPurchase(
        UUID uuid,
        String purchaseNumber,
        Long supplierId,
        String supplierInvoiceNo,
        java.time.LocalDate purchaseDate,
        String notes
    );

    PurchaseProduct createPurchaseProduct(
        UUID uuid,
        UUID purchaseUuid,
        Long productId,
        BigDecimal quantity,
        BigDecimal purchasePrice,
        BigDecimal mrp,
        BigDecimal purchasePercentage,
        BigDecimal salesPercentage,
        BigDecimal discountAmount,
        BigDecimal taxPercent,
        BigDecimal taxAmount,
        BigDecimal lineTotal
    );

    default PurchaseProduct createPurchaseProduct(
        UUID uuid,
        UUID purchaseUuid,
        Long productId,
        BigDecimal quantity,
        BigDecimal purchasePrice,
        BigDecimal purchasePercentage,
        BigDecimal salesPercentage,
        BigDecimal discountAmount,
        BigDecimal taxPercent,
        BigDecimal taxAmount,
        BigDecimal lineTotal
    ) {
        return createPurchaseProduct(uuid, purchaseUuid, productId, quantity, purchasePrice,
            null, purchasePercentage, salesPercentage, discountAmount, taxPercent, taxAmount, lineTotal);
    }

    default PurchaseProduct createPurchaseProduct(
        UUID uuid,
        UUID purchaseUuid,
        Long productId,
        BigDecimal quantity,
        BigDecimal purchasePrice,
        BigDecimal discountAmount,
        BigDecimal taxPercent,
        BigDecimal taxAmount,
        BigDecimal lineTotal
    ) {
        return createPurchaseProduct(uuid, purchaseUuid, productId, quantity, purchasePrice,
            null, null, discountAmount, taxPercent, taxAmount, lineTotal);
    }

    void updatePurchaseTotals(
        UUID purchaseUuid,
        BigDecimal subtotal,
        BigDecimal discountTotal,
        BigDecimal taxTotal,
        BigDecimal grandTotal
    );

    Optional<Purchase> findByUuid(UUID uuid);

    List<Purchase> findAll();

    List<Purchase> findPaged(
        int offset,
        int limit,
        String search,
        String status,
        String sortBy,
        String sortDir
    );

    long countPaged(
        String search,
        String status
    );
    
    Optional<Purchase> findByUuidForUpdate(UUID uuid);

    boolean markReceived(UUID purchaseUuid);

    default void updateProductPricingOnReceive(
        Long productId,
        BigDecimal purchasePrice,
        BigDecimal mrp,
        BigDecimal purchasePercentage,
        BigDecimal salesPercentage
    ) {}

    boolean existsBySupplierInvoiceNoExcludingPurchase(
        Long supplierId,
        String invoiceNo,
        UUID excludePurchaseUuid
    );

    void updateDraftPurchase(
        UUID purchaseUuid,
        Long supplierId,
        String supplierInvoiceNo,
        java.time.LocalDate purchaseDate,
        String notes
    );

    void deleteProductsByPurchaseId(Long purchaseId);

    boolean cancelDraft(UUID purchaseUuid);

    List<Purchase> findPaged(
        int offset,
        int limit,
        String search,
        String status,
        String paymentStatus,
        UUID supplierUuid,
        java.time.LocalDate fromDate,
        java.time.LocalDate toDate,
        boolean onlyOutstanding,
        String sortBy,
        String sortDir
    );

    long countPaged(
        String search,
        String status,
        String paymentStatus,
        UUID supplierUuid,
        java.time.LocalDate fromDate,
        java.time.LocalDate toDate,
        boolean onlyOutstanding
    );

    default java.util.Map<Long, BigDecimal> findReturnedQuantitiesByPurchaseId(Long purchaseId) {
        return java.util.Map.of();
    }

    default java.util.Map<Long, BigDecimal> findSettledAmountsByPurchaseIds(List<Long> purchaseIds) {
        return java.util.Map.of();
    }

    default PurchaseReturnFinancials findPurchaseReturnFinancials(Long purchaseId) {
        return new PurchaseReturnFinancials(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    record PurchaseReturnFinancials(
        BigDecimal totalReturnAmount,
        BigDecimal totalRefundedAmount,
        BigDecimal totalCreditAppliedAmount
    ) {}

}
