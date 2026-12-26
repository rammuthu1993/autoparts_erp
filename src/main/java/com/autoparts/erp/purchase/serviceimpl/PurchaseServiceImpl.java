package com.autoparts.erp.purchase.serviceimpl;

import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.common.util.PaginationUtils;
import com.autoparts.erp.common.exception.ApiException;
import com.autoparts.erp.inventory.exception.InventoryErrorCode;
import com.autoparts.erp.inventory.service.InventoryService;
import com.autoparts.erp.inventory.service.MrpBatchService;
import com.autoparts.erp.purchase.dto.PurchaseCreateRequest;
import com.autoparts.erp.purchase.dto.PurchaseProductRequest;
import com.autoparts.erp.purchase.dto.PurchaseProductResponse;
import com.autoparts.erp.purchase.dto.PurchaseResponse;
import com.autoparts.erp.purchase.exception.PurchaseErrorCode;
import com.autoparts.erp.purchase.enums.PurchasePaymentStatus;
import com.autoparts.erp.purchase.model.Purchase;
import com.autoparts.erp.purchase.model.PurchaseProduct;
import com.autoparts.erp.purchase.model.PurchaseStatus;
import com.autoparts.erp.purchase.repository.PurchaseRepository;

import com.autoparts.erp.purchase.service.PurchaseService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.autoparts.erp.product.service.ProductSupplierPricingService;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Autowired;
@Service
@Transactional(readOnly = true)
@AdminOrManager
public class PurchaseServiceImpl implements PurchaseService {

    private final PurchaseRepository repository;
    private final InventoryService inventoryService;
    private final AuditLogService auditLogService;
    private final ProductSupplierPricingService productSupplierPricingService;
    private final MrpBatchService mrpBatchService;

    public PurchaseServiceImpl(
            PurchaseRepository repository,
            InventoryService inventoryService,
            AuditLogService auditLogService
    ) {
        this(repository, inventoryService, auditLogService, null, null);
    }

    @Autowired
    public PurchaseServiceImpl(
            PurchaseRepository repository,
            InventoryService inventoryService,
            AuditLogService auditLogService,
            ProductSupplierPricingService productSupplierPricingService,
            MrpBatchService mrpBatchService
    ) {
        this.repository = repository;
        this.inventoryService = inventoryService;
        this.auditLogService = auditLogService;
        this.productSupplierPricingService = productSupplierPricingService;
        this.mrpBatchService = mrpBatchService;
    }

    // ---------------------------------------------------------
    // CREATE PURCHASE DRAFT
    // ---------------------------------------------------------

    @Override
    @Transactional
    @RequiresPermission("PURCHASES.CREATE")
    public PurchaseResponse create(PurchaseCreateRequest request) {

        validateUniqueProducts(request.products());

        if (!repository.supplierExistsAndActive(request.supplierId())) {
            throw new ApiException(
                    PurchaseErrorCode.SUPPLIER_NOT_FOUND
            );
        }

        String invoiceNo = request.supplierInvoiceNo().trim();

        if (repository.existsBySupplierInvoiceNo(
                request.supplierId(), invoiceNo
        )) {
            throw new ApiException(
                    PurchaseErrorCode.PURCHASE_ALREADY_EXISTS
            );
        }

        for (PurchaseProductRequest product : request.products()) {
            if (!repository.productExistsAndActive(product.productId())) {
                throw new ApiException(
                        PurchaseErrorCode.PRODUCT_NOT_FOUND
                );
            }
        }

        UUID purchaseUuid = UUID.randomUUID();
        String purchaseNumber = repository.nextPurchaseNumber();

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;
        BigDecimal grandTotal = BigDecimal.ZERO;

        // Calculate all totals before inserting the header.
        for (PurchaseProductRequest product : request.products()) {

            BigDecimal gross = product.quantity()
                    .multiply(product.purchasePrice())
                    .setScale(2, RoundingMode.HALF_UP);

            BigDecimal discount = money(product.discountAmount());

            if (discount.compareTo(gross) > 0) {
                throw new ApiException(
                        PurchaseErrorCode.INVALID_PURCHASE_DATA
                );
            }

            BigDecimal taxable = gross.subtract(discount);

            BigDecimal tax = taxable
                    .multiply(product.taxPercent())
                    .divide(
                            new BigDecimal("100"),
                            2,
                            RoundingMode.HALF_UP
                    );

            subtotal = subtotal.add(gross);
            discountTotal = discountTotal.add(discount);
            taxTotal = taxTotal.add(tax);
            grandTotal = grandTotal.add(taxable).add(tax);
        }
        if (Boolean.TRUE.equals(request.roundOffEnabled())) {
            grandTotal = grandTotal.setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP);
        }

        try {

            repository.createPurchase(
                    purchaseUuid,
                    purchaseNumber,
                    request.supplierId(),
                    invoiceNo,
                    request.purchaseDate(),
                    clean(request.notes())
            );

            for (PurchaseProductRequest product : request.products()) {

                BigDecimal gross = product.quantity()
                        .multiply(product.purchasePrice())
                        .setScale(2, RoundingMode.HALF_UP);

                BigDecimal discount = money(product.discountAmount());
                BigDecimal taxable = gross.subtract(discount);

                BigDecimal tax = taxable
                        .multiply(product.taxPercent())
                        .divide(
                                new BigDecimal("100"),
                                2,
                                RoundingMode.HALF_UP
                        );

                BigDecimal lineTotal = taxable.add(tax);

                repository.createPurchaseProduct(
                        UUID.randomUUID(),
                        purchaseUuid,
                        product.productId(),
                        product.quantity(),
                        money(product.purchasePrice()),
                        product.mrp(),
                        product.purchasePercentage(),
                        product.salesPercentage(),
                        discount,
                        product.taxPercent(),
                        tax,
                        lineTotal
                );
            }

            repository.updatePurchaseTotals(
                    purchaseUuid,
                    subtotal,
                    discountTotal,
                    taxTotal,
                    grandTotal
            );

        } catch (DuplicateKeyException exception) {

            if (isConstraint(
                    exception,
                    "uq_purchase_supplier_invoice_normalized"
            )) {
                throw new ApiException(
                        PurchaseErrorCode.PURCHASE_ALREADY_EXISTS
                );
            }

            if (isConstraint(
                    exception,
                    "uq_purchase_products_product"
            )) {
                throw new ApiException(
                        PurchaseErrorCode.PURCHASE_PRODUCT_ALREADY_EXISTS
                );
            }

            throw exception;
        }

        // Audit purchase creation.
        auditLogService.log(
                "CREATE",
                "PURCHASE",
                purchaseNumber,
                "Purchase draft created",
                null,
                Map.of(
                        "purchaseUuid", purchaseUuid.toString(),
                        "purchaseNumber", purchaseNumber,
                        "supplierId", request.supplierId(),
                        "supplierInvoiceNo", invoiceNo,
                        "purchaseDate", request.purchaseDate().toString(),
                        "subtotal", subtotal,
                        "discountTotal", discountTotal,
                        "taxTotal", taxTotal,
                        "grandTotal", grandTotal,
                        "status", PurchaseStatus.DRAFT.name()
                )
        );

        return findByUuid(purchaseUuid);
    }

    // ---------------------------------------------------------
    // FIND ALL PURCHASES
    // ---------------------------------------------------------

    @Override
    @RequiresPermission("PURCHASES.VIEW")
    public List<PurchaseResponse> findAll() {

        return repository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    @RequiresPermission("PURCHASES.VIEW")
    public PageResponse<PurchaseResponse> findPaged(
            int page,
            int size,
            String search,
            String status,
            String sortBy,
            String sortDir
    ) {
        return findPaged(page, size, search, status, null, null, null, null, false, sortBy, sortDir);
    }

    @Override
    @Transactional(readOnly = true)
    @RequiresPermission("PURCHASES.VIEW")
    public PageResponse<PurchaseResponse> findPaged(
            int page,
            int size,
            String search,
            String status,
            String paymentStatus,
            UUID supplierUuid,
            LocalDate fromDate,
            LocalDate toDate,
            boolean onlyOutstanding,
            String sortBy,
            String sortDir
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        int offset = PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<Purchase> pagedPurchases = repository.findPaged(
                offset,
                safeSize,
                search,
                status,
                paymentStatus,
                supplierUuid,
                fromDate,
                toDate,
                onlyOutstanding,
                sortBy,
                sortDir
        );
        Map<Long, BigDecimal> settledByPurchaseId = repository.findSettledAmountsByPurchaseIds(
                pagedPurchases.stream().map(Purchase::id).toList()
        );
        List<PurchaseResponse> content = pagedPurchases.stream()
                .map(purchase -> toResponse(purchase, settledByPurchaseId.getOrDefault(purchase.id(), BigDecimal.ZERO)))
                .toList();

        long total = repository.countPaged(
                search, status, paymentStatus, supplierUuid, fromDate, toDate, onlyOutstanding
        );
        return PageResponse.of(content, safePage, safeSize, total);
    }

    @Override
    @AdminOrManager
    @Transactional
    @RequiresPermission("PURCHASES.UPDATE")
    public PurchaseResponse updateDraft(UUID uuid, PurchaseCreateRequest request) {
        Purchase existing = repository.findByUuidForUpdate(uuid)
                .orElseThrow(() -> new ApiException(PurchaseErrorCode.PURCHASE_NOT_FOUND));

        if (existing.status() != PurchaseStatus.DRAFT) {
            throw new ApiException(PurchaseErrorCode.PURCHASE_ALREADY_RECEIVED);
        }

        validateUniqueProducts(request.products());

        if (!repository.supplierExistsAndActive(request.supplierId())) {
            throw new ApiException(PurchaseErrorCode.SUPPLIER_NOT_FOUND);
        }

        String invoiceNo = request.supplierInvoiceNo().trim();
        if (repository.existsBySupplierInvoiceNoExcludingPurchase(request.supplierId(), invoiceNo, uuid)) {
            throw new ApiException(PurchaseErrorCode.PURCHASE_ALREADY_EXISTS);
        }

        for (PurchaseProductRequest product : request.products()) {
            if (!repository.productExistsAndActive(product.productId())) {
                throw new ApiException(PurchaseErrorCode.PRODUCT_NOT_FOUND);
            }
        }

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;
        BigDecimal grandTotal = BigDecimal.ZERO;

        for (PurchaseProductRequest product : request.products()) {
            BigDecimal gross = product.quantity().multiply(product.purchasePrice()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal discount = money(product.discountAmount());
            if (discount.compareTo(gross) > 0) {
                throw new ApiException(PurchaseErrorCode.INVALID_PURCHASE_DATA);
            }
            BigDecimal taxable = gross.subtract(discount);
            BigDecimal tax = taxable.multiply(product.taxPercent()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            subtotal = subtotal.add(gross);
            discountTotal = discountTotal.add(discount);
            taxTotal = taxTotal.add(tax);
            grandTotal = grandTotal.add(taxable).add(tax);
        }
        if (Boolean.TRUE.equals(request.roundOffEnabled())) {
            grandTotal = grandTotal.setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP);
        }

        repository.updateDraftPurchase(uuid, request.supplierId(), invoiceNo, request.purchaseDate(), clean(request.notes()));
        repository.deleteProductsByPurchaseId(existing.id());

        for (PurchaseProductRequest product : request.products()) {
            BigDecimal gross = product.quantity().multiply(product.purchasePrice()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal discount = money(product.discountAmount());
            BigDecimal taxable = gross.subtract(discount);
            BigDecimal tax = taxable.multiply(product.taxPercent()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = taxable.add(tax);
            repository.createPurchaseProduct(
                    UUID.randomUUID(),
                    uuid,
                    product.productId(),
                    product.quantity(),
                    money(product.purchasePrice()),
                    product.mrp(),
                    product.purchasePercentage(),
                    product.salesPercentage(),
                    discount,
                    product.taxPercent(),
                    tax,
                    lineTotal
            );
        }

        repository.updatePurchaseTotals(uuid, subtotal, discountTotal, taxTotal, grandTotal);

        auditLogService.log(
                "UPDATE",
                "PURCHASE",
                existing.purchaseNumber(),
                "Purchase draft updated",
                Map.of("grandTotal", existing.grandTotal()),
                Map.of("grandTotal", grandTotal, "supplierInvoiceNo", invoiceNo)
        );

        return findByUuid(uuid);
    }

    @Override
    @AdminOrManager
    @Transactional
    @RequiresPermission("PURCHASES.CANCEL")
    public PurchaseResponse cancelDraft(UUID uuid, String reason) {
        Purchase existing = repository.findByUuidForUpdate(uuid)
                .orElseThrow(() -> new ApiException(PurchaseErrorCode.PURCHASE_NOT_FOUND));

        if (existing.status() != PurchaseStatus.DRAFT) {
            throw new ApiException(PurchaseErrorCode.PURCHASE_ALREADY_RECEIVED);
        }

        String trimmedReason = reason != null ? reason.trim() : "";
        if (trimmedReason.isEmpty()) {
            throw new ApiException(PurchaseErrorCode.INVALID_PURCHASE_DATA);
        }

        if (!repository.cancelDraft(uuid)) {
            throw new ApiException(PurchaseErrorCode.PURCHASE_ALREADY_RECEIVED);
        }

        auditLogService.log(
                "CANCEL",
                "PURCHASE",
                existing.purchaseNumber(),
                "Purchase draft cancelled: " + trimmedReason,
                Map.of("status", existing.status().name()),
                Map.of("status", PurchaseStatus.CANCELLED.name())
        );

        return findByUuid(uuid);
    }

    // ---------------------------------------------------------
    // FIND PURCHASE BY UUID
    // ---------------------------------------------------------

    @Override
    @RequiresPermission("PURCHASES.VIEW")
    public PurchaseResponse findByUuid(UUID uuid) {

        Purchase purchase = repository.findByUuid(uuid)
                .orElseThrow(() ->
                        new ApiException(
                                PurchaseErrorCode.PURCHASE_NOT_FOUND
                        )
                );

        return toResponse(purchase);
    }

    // ---------------------------------------------------------
    // VALIDATE UNIQUE PRODUCTS
    // ---------------------------------------------------------

    private void validateUniqueProducts(
            List<PurchaseProductRequest> products
    ) {

        Set<Long> productIds = new HashSet<>();

        for (PurchaseProductRequest product : products) {

            if (!productIds.add(product.productId())) {
                throw new ApiException(
                        PurchaseErrorCode.PURCHASE_PRODUCT_ALREADY_EXISTS
                );
            }
        }
    }

    // ---------------------------------------------------------
    // BUILD PURCHASE RESPONSE
    // ---------------------------------------------------------

    private PurchaseResponse toResponse(Purchase purchase) {
        BigDecimal settled = repository.findSettledAmountsByPurchaseIds(List.of(purchase.id()))
                .getOrDefault(purchase.id(), BigDecimal.ZERO);
        return toResponse(purchase, settled);
    }

    private PurchaseResponse toResponse(Purchase purchase, BigDecimal settledAmount) {

        String returnStatus = purchase.returnStatus() != null ? purchase.returnStatus() : "NO_RETURN";
        boolean hasReturns = purchase.status() == PurchaseStatus.RECEIVED && !"NO_RETURN".equals(returnStatus);
        Map<Long, BigDecimal> returnedQuantities = hasReturns
                ? repository.findReturnedQuantitiesByPurchaseId(purchase.id())
                : Map.of();
        PurchaseRepository.PurchaseReturnFinancials financials = hasReturns
                ? repository.findPurchaseReturnFinancials(purchase.id())
                : new PurchaseRepository.PurchaseReturnFinancials(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        BigDecimal totalReturnAmount = financials.totalReturnAmount() != null ? financials.totalReturnAmount() : BigDecimal.ZERO;
        BigDecimal totalRefundedAmount = financials.totalRefundedAmount() != null ? financials.totalRefundedAmount() : BigDecimal.ZERO;
        BigDecimal totalCreditAppliedAmount = financials.totalCreditAppliedAmount() != null ? financials.totalCreditAppliedAmount() : BigDecimal.ZERO;
        BigDecimal outstandingRefundAmount = totalReturnAmount
                .subtract(totalRefundedAmount)
                .subtract(totalCreditAppliedAmount)
                .max(BigDecimal.ZERO);

        List<PurchaseProductResponse> products = purchase.products()
                .stream()
                .map(product -> toProductResponse(
                        product,
                        returnedQuantities.getOrDefault(product.id(), BigDecimal.ZERO)
                ))
                .toList();

        BigDecimal grandTotal = money(purchase.grandTotal());
        BigDecimal paidAmount;
        BigDecimal balanceAmount;
        PurchasePaymentStatus paymentStatus;
        if (purchase.status() == PurchaseStatus.DRAFT || purchase.status() == PurchaseStatus.CANCELLED) {
            paidAmount = money(BigDecimal.ZERO);
            balanceAmount = money(BigDecimal.ZERO);
            paymentStatus = PurchasePaymentStatus.UNPAID;
        } else {
            paidAmount = money(settledAmount != null ? settledAmount : BigDecimal.ZERO);
            balanceAmount = money(grandTotal.subtract(paidAmount)).max(BigDecimal.ZERO);
            if (paidAmount.compareTo(BigDecimal.ZERO) <= 0) {
                paymentStatus = PurchasePaymentStatus.UNPAID;
            } else if (balanceAmount.compareTo(BigDecimal.ZERO) <= 0) {
                paymentStatus = PurchasePaymentStatus.PAID;
            } else {
                paymentStatus = PurchasePaymentStatus.PARTIALLY_PAID;
            }
        }

        BigDecimal exactTotal = money(purchase.subtotal().subtract(purchase.discountTotal()).add(purchase.taxTotal()));
        BigDecimal roundOffAmount = money(purchase.grandTotal().subtract(exactTotal));

        return new PurchaseResponse(
                purchase.id(),
                purchase.uuid(),
                purchase.purchaseNumber(),
                purchase.supplierId(),
                purchase.supplierName(),
                purchase.supplierInvoiceNo(),
                purchase.purchaseDate(),
                purchase.status(),
                returnStatus,
                purchase.subtotal(),
                purchase.discountTotal(),
                purchase.taxTotal(),
                roundOffAmount,
                purchase.grandTotal(),
                totalReturnAmount,
                totalRefundedAmount,
                totalCreditAppliedAmount,
                outstandingRefundAmount,
                paidAmount,
                balanceAmount,
                paymentStatus,
                purchase.notes(),
                products,
                purchase.createdAt(),
                purchase.updatedAt(),
                purchase.receivedAt()
        );
    }

    // ---------------------------------------------------------
    // BUILD PURCHASE PRODUCT RESPONSE
    // ---------------------------------------------------------

    private PurchaseProductResponse toProductResponse(
            PurchaseProduct product,
            BigDecimal returnedQuantity
    ) {
        BigDecimal safeReturned = returnedQuantity != null ? returnedQuantity : BigDecimal.ZERO;
        BigDecimal remaining = product.quantity().subtract(safeReturned).max(BigDecimal.ZERO);

        return new PurchaseProductResponse(
                product.uuid(),
                product.productId(),
                product.productCode(),
                product.partNo(),
                product.productName(),
                product.quantity(),
                safeReturned,
                remaining,
                product.purchasePrice(),
                product.mrp() != null ? product.mrp() : BigDecimal.ZERO,
                product.purchasePercentage() != null ? product.purchasePercentage() : BigDecimal.ZERO,
                product.salesPercentage() != null ? product.salesPercentage() : BigDecimal.ZERO,
                product.discountAmount(),
                product.taxPercent(),
                product.taxAmount(),
                product.lineTotal()
        );
    }

    // ---------------------------------------------------------
    // RECEIVE PURCHASE
    // ---------------------------------------------------------

    @Override
    @Transactional
    @RequiresPermission("PURCHASES.RECEIVE")
    public PurchaseResponse receive(UUID uuid) {

        Purchase purchase = repository.findByUuidForUpdate(uuid)
                .orElseThrow(() ->
                        new ApiException(
                                PurchaseErrorCode.PURCHASE_NOT_FOUND
                        )
                );

        if (purchase.status() == PurchaseStatus.RECEIVED) {
            throw new ApiException(
                    PurchaseErrorCode.PURCHASE_ALREADY_RECEIVED
            );
        }

        if (purchase.status() != PurchaseStatus.DRAFT) {
            throw new ApiException(
                    PurchaseErrorCode.PURCHASE_NOT_DRAFT
            );
        }

        if (purchase.products() == null
                || purchase.products().isEmpty()) {
            throw new ApiException(
                    PurchaseErrorCode.PURCHASE_PRODUCTS_NOT_FOUND
            );
        }

        // Sort products to maintain a consistent stock update order.
        List<PurchaseProduct> products = purchase.products()
                .stream()
                .sorted(Comparator.comparing(PurchaseProduct::productId))
                .toList();

        // Increase inventory for every purchased product.
        for (PurchaseProduct product : products) {

            try {

                inventoryService.increaseStock(
                        product.productId(),
                        product.quantity(),
                        purchase.id()
                );

                if (productSupplierPricingService != null) {
                    productSupplierPricingService.upsertSupplierPricing(
                            product.productId(),
                            purchase.supplierId(),
                            product.purchasePrice(),
                            product.purchasePercentage(),
                            product.salesPercentage(),
                            purchase.id()
                    );
                }

                repository.updateProductPricingOnReceive(
                        product.productId(),
                        product.purchasePrice(),
                        product.mrp(),
                        product.purchasePercentage(),
                        product.salesPercentage()
                );

                if (mrpBatchService != null) {
                    mrpBatchService.recordPurchaseReceipt(
                            product.productId(),
                            product.mrp(),
                            product.purchasePrice(),
                            product.purchasePercentage(),
                            product.salesPercentage(),
                            product.quantity(),
                            null,
                            purchase.purchaseDate(),
                            purchase.id()
                    );
                }

            } catch (ApiException exception) {

                if (exception.getError()
                        == InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND) {

                    throw new ApiException(
                            PurchaseErrorCode.PRODUCT_NOT_FOUND
                    );
                }

                throw exception;
            }
        }

        // Mark purchase as received after successful stock updates.
        if (!repository.markReceived(uuid)) {
            throw new ApiException(
                    PurchaseErrorCode.PURCHASE_NOT_DRAFT
            );
        }

        // Audit purchase receipt.
        auditLogService.log(
                "APPROVE",
                "PURCHASE",
                purchase.purchaseNumber(),
                "Purchase received and inventory updated",
                Map.of(
                        "status", PurchaseStatus.DRAFT.name()
                ),
                Map.of(
                        "status", PurchaseStatus.RECEIVED.name(),
                        "purchaseNumber", purchase.purchaseNumber(),
                        "grandTotal", purchase.grandTotal(),
                        "productCount", products.size()
                )
        );

        return findByUuid(uuid);
    }

    // ---------------------------------------------------------
    // MONEY ROUNDING
    // ---------------------------------------------------------

    private BigDecimal money(BigDecimal value) {

        return value.setScale(2, RoundingMode.HALF_UP);
    }

    // ---------------------------------------------------------
    // CLEAN STRING
    // ---------------------------------------------------------

    private String clean(String value) {

        return value == null || value.isBlank()
                ? null
                : value.trim();
    }

    // ---------------------------------------------------------
    // CHECK DATABASE CONSTRAINT
    // ---------------------------------------------------------

    private boolean isConstraint(
            DuplicateKeyException exception,
            String constraintName
    ) {

        Throwable cause = exception;

        while (cause != null) {

            if (cause.getMessage() != null
                    && cause.getMessage().contains(constraintName)) {
                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }
}
