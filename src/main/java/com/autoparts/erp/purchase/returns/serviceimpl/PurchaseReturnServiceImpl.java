package com.autoparts.erp.purchase.returns.serviceimpl;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.AuthenticatedUser;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.service.CashRegisterService;
import com.autoparts.erp.inventory.service.MrpBatchService;
import com.autoparts.erp.purchase.returns.dto.*;
import com.autoparts.erp.purchase.returns.enums.SupplierRefundPaymentMethod;
import com.autoparts.erp.purchase.returns.model.*;
import com.autoparts.erp.purchase.returns.repository.PurchaseReturnRepository;
import com.autoparts.erp.purchase.returns.repository.PurchaseReturnRepository.OriginalPurchaseProduct;
import com.autoparts.erp.purchase.returns.repository.PurchaseReturnRepository.PurchaseInfo;
import com.autoparts.erp.purchase.returns.service.PurchaseReturnService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class PurchaseReturnServiceImpl implements PurchaseReturnService {

    private static final int MONEY_SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private final PurchaseReturnRepository repository;
    private final CurrentUserService currentUserService;
    private final CashRegisterService cashRegisterService;
    private final AuditLogService auditLogService;
    private final MrpBatchService mrpBatchService;

    public PurchaseReturnServiceImpl(
            PurchaseReturnRepository repository,
            CurrentUserService currentUserService,
            CashRegisterService cashRegisterService
    ) {
        this(repository, currentUserService, cashRegisterService, null, null);
    }

    public PurchaseReturnServiceImpl(
            PurchaseReturnRepository repository,
            CurrentUserService currentUserService,
            CashRegisterService cashRegisterService,
            AuditLogService auditLogService
    ) {
        this(repository, currentUserService, cashRegisterService, auditLogService, null);
    }

    @Autowired
    public PurchaseReturnServiceImpl(
            PurchaseReturnRepository repository,
            CurrentUserService currentUserService,
            CashRegisterService cashRegisterService,
            AuditLogService auditLogService,
            MrpBatchService mrpBatchService
    ) {
        this.repository = repository;
        this.currentUserService = currentUserService;
        this.cashRegisterService = cashRegisterService;
        this.auditLogService = auditLogService;
        this.mrpBatchService = mrpBatchService;
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("PURCHASE_RETURNS.CREATE")
    public PurchaseReturnResponse createReturn(
            UUID purchaseUuid,
            PurchaseReturnRequest request
    ) {
        PurchaseInfo purchase = repository
            .findPurchaseByUuidForUpdate(purchaseUuid)
            .orElseThrow(() -> notFound("Purchase not found"));

        if (!"RECEIVED".equals(purchase.status())) {
            throw badRequest(
                "Only received purchases can be returned"
            );
        }

        if (request.products() == null || request.products().isEmpty()) {
            throw badRequest("At least one product is required");
        }

        List<OriginalPurchaseProduct> originalProducts =
            repository.findPurchaseProducts(purchase.id());

        Map<UUID, OriginalPurchaseProduct> productMap = new HashMap<>();

        for (OriginalPurchaseProduct product : originalProducts) {
            productMap.put(product.uuid(), product);
        }

        Set<UUID> processedProducts = new HashSet<>();

        UUID returnUuid = UUID.randomUUID();

        PurchaseReturn newReturn = new PurchaseReturn(
            null,
            returnUuid,
            repository.generateReturnNumber(),
            purchase.id(),
            OffsetDateTime.now(),
            request.reason().trim(),
            clean(request.notes()),
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            null,
            null
        );

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;
        BigDecimal returnTotal = BigDecimal.ZERO;

        List<PurchaseReturnProduct> returnProducts = new ArrayList<>();

        for (PurchaseReturnProductRequest productRequest : request.products()) {

            if (!processedProducts.add(productRequest.purchaseProductUuid())) {
                throw badRequest(
                    "Duplicate purchase product in return request"
                );
            }

            OriginalPurchaseProduct original = productMap.get(
                productRequest.purchaseProductUuid()
            );

            if (original == null) {
                throw badRequest(
                    "Product does not belong to this purchase"
                );
            }

            BigDecimal quantity = productRequest.quantity();

            if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
                throw badRequest("Return quantity must be greater than zero");
            }

            BigDecimal previousQuantity =
                repository.getPreviouslyReturnedQuantity(original.id());

            BigDecimal remainingQuantity =
                original.quantity().subtract(previousQuantity);

            if (quantity.compareTo(remainingQuantity) > 0) {
                throw badRequest(
                    "Return quantity exceeds remaining received quantity for product "
                        + original.productCode()
                        + ". Remaining quantity: "
                        + remainingQuantity
                );
            }

            BigDecimal newReturnedQuantity =
                previousQuantity.add(quantity);

            boolean finalReturn = newReturnedQuantity.compareTo(
                original.quantity()
            ) == 0;

            BigDecimal discount = allocateAmount(
                original.discountAmount(),
                original.quantity(),
                quantity,
                repository.getPreviouslyReturnedAmount(
                    original.id(), "discount_amount"
                ),
                finalReturn
            );

            BigDecimal tax = allocateAmount(
                original.taxAmount(),
                original.quantity(),
                quantity,
                repository.getPreviouslyReturnedAmount(
                    original.id(), "tax_amount"
                ),
                finalReturn
            );

            BigDecimal lineTotal = allocateAmount(
                original.lineTotal(),
                original.quantity(),
                quantity,
                repository.getPreviouslyReturnedAmount(
                    original.id(), "line_total"
                ),
                finalReturn
            );

            BigDecimal lineSubtotal = money(
                original.purchasePrice().multiply(quantity)
            );

            PurchaseReturnProduct returnProduct =
                new PurchaseReturnProduct(
                    null,
                    UUID.randomUUID(),
                    null,
                    original.id(),
                    original.productId(),
                    original.productCode(),
                    original.productName(),
                    quantity,
                    original.purchasePrice(),
                    discount,
                    original.taxPercent(),
                    tax,
                    lineTotal
                );

            returnProducts.add(returnProduct);

            subtotal = subtotal.add(lineSubtotal);
            discountTotal = discountTotal.add(discount);
            taxTotal = taxTotal.add(tax);
            returnTotal = returnTotal.add(lineTotal);
        }

        subtotal = money(subtotal);
        discountTotal = money(discountTotal);
        taxTotal = money(taxTotal);
        if (request.returnAmount() != null && request.returnAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw badRequest("Return amount must be greater than zero");
        }
        returnTotal = money(request.returnAmount() != null ? request.returnAmount() : BigDecimal.ZERO);
        String initialReturnStatus = returnTotal.compareTo(BigDecimal.ZERO) > 0
                ? "RETURN_AMOUNT_SET"
                : "RETURN_AMOUNT_PENDING";

        PurchaseReturn savedReturn = repository.createReturn(
            new PurchaseReturn(
                null,
                returnUuid,
                newReturn.returnNumber(),
                purchase.id(),
                newReturn.returnDate(),
                newReturn.reason(),
                newReturn.notes(),
                subtotal,
                discountTotal,
                taxTotal,
                returnTotal,
                initialReturnStatus,
                null,
                null
            )
        );

        for (PurchaseReturnProduct product : returnProducts) {

            PurchaseReturnProduct savedProduct =
                new PurchaseReturnProduct(
                    null,
                    product.uuid(),
                    savedReturn.id(),
                    product.purchaseProductId(),
                    product.productId(),
                    product.productCode(),
                    product.productName(),
                    product.quantity(),
                    product.purchasePrice(),
                    product.discountAmount(),
                    product.taxPercent(),
                    product.taxAmount(),
                    product.lineTotal()
                );

            repository.createReturnProduct(savedProduct);

            // Lock the product stock row before reducing stock.
            BigDecimal quantityBefore =
                repository.getProductQuantityForUpdate(product.productId());

            if (quantityBefore.compareTo(product.quantity()) < 0) {
                throw badRequest(
                    "Insufficient stock to return product "
                        + product.productCode()
                );
            }

            BigDecimal quantityAfter =
                quantityBefore.subtract(product.quantity());

            repository.decreaseProductQuantity(
                product.productId(),
                product.quantity()
            );

            repository.createPurchaseReturnInventoryMovement(
                UUID.randomUUID(),
                product.productId(),
                savedReturn.id(),
                product.quantity().negate(),
                quantityBefore,
                quantityAfter
            );

            if (mrpBatchService != null) {
                mrpBatchService.consumePurchaseReturn(
                    product.productId(),
                    product.quantity(),
                    product.purchaseProductId()
                );
            }
        }

        UUID creditUuid = null;
        if (returnTotal.compareTo(BigDecimal.ZERO) > 0) {
            creditUuid = UUID.randomUUID();
            repository.createSupplierCredit(
                creditUuid,
                savedReturn.id(),
                returnTotal
            );
            audit("CREATE", "SUPPLIER_CREDIT", creditUuid.toString(),
                "Supplier credit created for purchase return " + savedReturn.returnNumber(),
                null,
                Map.of("purchaseReturnUuid", savedReturn.uuid().toString(), "amount", returnTotal));
        }

        BigDecimal immediateRefund = money(
            request.immediateRefundAmount() == null ? BigDecimal.ZERO : request.immediateRefundAmount()
        );
        if (immediateRefund.compareTo(BigDecimal.ZERO) < 0 || immediateRefund.compareTo(returnTotal) > 0) {
            throw badRequest("Immediate refund cannot exceed the return amount");
        }
        if (immediateRefund.compareTo(BigDecimal.ZERO) > 0) {
            if (creditUuid == null) {
                throw badRequest("Enter the return amount before recording an immediate refund");
            }
            if (request.refundPaymentMethod() == null) {
                throw badRequest("Refund payment method is required for an immediate refund");
            }
            recordRefundForCredit(creditUuid, new SupplierRefundRequest(
                request.refundPaymentMethod(),
                request.refundFundType(),
                immediateRefund,
                request.refundDate(),
                request.refundReferenceNumber(),
                request.refundNotes(),
                request.refundIdempotencyKey()
            ));
        }

        String updatedPurchaseReturnStatus = repository.calculatePurchaseReturnStatus(purchase.id());
        repository.updatePurchaseReturnStatus(purchase.id(), updatedPurchaseReturnStatus);

        audit("CREATE", "PURCHASE_RETURN", savedReturn.uuid().toString(),
            "Purchase return created: " + savedReturn.returnNumber(),
            null,
            Map.of(
                "returnNumber", savedReturn.returnNumber(),
                "purchaseUuid", purchase.uuid().toString(),
                "totalReturnAmount", returnTotal,
                "returnStatus", initialReturnStatus,
                "purchaseReturnStatus", updatedPurchaseReturnStatus
            ));

        audit("UPDATE", "PURCHASE", purchase.uuid().toString(),
            "Purchase invoice return status updated to " + updatedPurchaseReturnStatus,
            null,
            Map.of("returnStatus", updatedPurchaseReturnStatus, "purchaseReturnUuid", savedReturn.uuid().toString()));

        return findReturnByUuid(savedReturn.uuid());
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("PURCHASE_RETURNS.CREATE")
    public PurchaseReturnResponse setReturnAmount(UUID returnUuid, BigDecimal requestedAmount) {
        if (requestedAmount == null) {
            throw badRequest("Return amount is required");
        }
        BigDecimal amount = money(requestedAmount);
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw badRequest("Return amount must be greater than zero");
        }

        PurchaseReturn purchaseReturn = repository.findReturnByUuidForUpdate(returnUuid)
            .orElseThrow(() -> notFound("Purchase return not found"));

        Optional<SupplierCredit> existingCreditOpt = repository.findCreditByReturnId(purchaseReturn.id());
        if (existingCreditOpt.isPresent()) {
            SupplierCredit existingCredit = existingCreditOpt.get();
            BigDecimal refunded = repository.getRefundedAmount(existingCredit.id());
            BigDecimal applied = repository.getAppliedAmount(existingCredit.id());
            if (refunded.compareTo(BigDecimal.ZERO) > 0 || applied.compareTo(BigDecimal.ZERO) > 0) {
                throw badRequest("Cannot modify return amount after financial settlement has been recorded");
            }
            BigDecimal previousAmount = purchaseReturn.totalReturnAmount();
            repository.updateReturnAmount(purchaseReturn.id(), amount);
            repository.updateSupplierCreditAmount(existingCredit.id(), amount);
            repository.updateReturnStatus(purchaseReturn.id(), "RETURN_AMOUNT_SET");

            audit("UPDATE", "PURCHASE_RETURN", purchaseReturn.uuid().toString(),
                "Agreed purchase return amount updated for " + purchaseReturn.returnNumber(),
                Map.of("totalReturnAmount", previousAmount != null ? previousAmount : BigDecimal.ZERO),
                Map.of("totalReturnAmount", amount, "returnStatus", "RETURN_AMOUNT_SET"));
        } else {
            repository.updateReturnAmount(purchaseReturn.id(), amount);
            UUID creditUuid = UUID.randomUUID();
            repository.createSupplierCredit(creditUuid, purchaseReturn.id(), amount);
            repository.updateReturnStatus(purchaseReturn.id(), "RETURN_AMOUNT_SET");

            audit("UPDATE", "PURCHASE_RETURN", purchaseReturn.uuid().toString(),
                "Agreed purchase return amount set for " + purchaseReturn.returnNumber(),
                Map.of("totalReturnAmount", BigDecimal.ZERO, "returnStatus", "RETURN_AMOUNT_PENDING"),
                Map.of("totalReturnAmount", amount, "returnStatus", "RETURN_AMOUNT_SET"));

            audit("CREATE", "SUPPLIER_CREDIT", creditUuid.toString(),
                "Supplier credit created for purchase return " + purchaseReturn.returnNumber(),
                null,
                Map.of("purchaseReturnUuid", purchaseReturn.uuid().toString(), "amount", amount));
        }

        return findReturnByUuid(returnUuid);
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("PURCHASE_RETURNS.VIEW")
    public List<SupplierRefundResponse> getRefundHistory(UUID returnUuid) {
        PurchaseReturn purchaseReturn = repository.findReturnByUuid(returnUuid)
            .orElseThrow(() -> notFound("Purchase return not found"));
        return repository.findCreditByReturnId(purchaseReturn.id())
            .map(credit -> repository.findRefundsByCreditId(credit.id()))
            .orElse(List.of());
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("PURCHASE_RETURNS.VIEW")
    public PurchaseReturnResponse findReturnByUuid(UUID returnUuid) {

        PurchaseReturn purchaseReturn = repository
            .findReturnByUuid(returnUuid)
            .orElseThrow(() ->
                notFound("Purchase return not found")
            );

        PurchaseInfo purchase = repository
            .findPurchaseById(purchaseReturn.purchaseId())
            .orElseThrow(() ->
                notFound("Purchase not found")
            );

        return buildResponse(purchaseReturn, purchase);
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("PURCHASE_RETURNS.VIEW")
    public List<PurchaseReturnResponse> findReturnsByPurchaseUuid(UUID purchaseUuid) {
        PurchaseInfo purchase = repository.findPurchaseByUuid(purchaseUuid)
            .orElseThrow(() -> notFound("Purchase not found"));
        return repository.findReturnsByPurchaseId(purchase.id()).stream()
            .map(value -> buildResponse(value, purchase))
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    @AuthenticatedUser
    @RequiresPermission("PURCHASE_RETURNS.VIEW")
    public com.autoparts.erp.common.dto.PageResponse<PurchaseReturnResponse> findReturnsPaged(
            String search,
            String creditStatus,
            java.time.LocalDate fromDate,
            java.time.LocalDate toDate,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        int offset = com.autoparts.erp.common.util.PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<PurchaseReturn> rows = repository.findReturnsPaged(search, creditStatus, fromDate, toDate, offset, safeSize);
        long total = repository.countReturnsPaged(search, creditStatus, fromDate, toDate);

        List<PurchaseReturnResponse> content = rows.stream()
            .map(ret -> {
                PurchaseInfo purchase = repository.findPurchaseById(ret.purchaseId())
                    .orElseThrow(() -> notFound("Purchase not found"));
                return buildResponse(ret, purchase);
            })
            .toList();

        return com.autoparts.erp.common.dto.PageResponse.of(content, safePage, safeSize, total);
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("PURCHASE_RETURNS.CREATE")
    public SupplierCreditResponse recordRefund(
            UUID creditUuid,
            SupplierRefundRequest request
    ) {
        return recordRefundForCredit(creditUuid, request);
    }

    private SupplierCreditResponse recordRefundForCredit(UUID creditUuid, SupplierRefundRequest request) {
        String idempotencyKey = clean(request.idempotencyKey());
        if (idempotencyKey != null && repository.findRefundByIdempotencyKey(idempotencyKey).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate supplier refund submission");
        }

        SupplierCredit credit = repository
            .findCreditByUuidForUpdate(creditUuid)
            .orElseThrow(() -> notFound("Supplier credit not found"));

        BigDecimal refunded = repository.getRefundedAmount(credit.id());
        BigDecimal applied = repository.getAppliedAmount(credit.id());

        BigDecimal available = credit.amount()
            .subtract(refunded)
            .subtract(applied);

        if (request.amount() == null) {
            throw badRequest("Refund amount is required");
        }
        BigDecimal amount = money(request.amount());

        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw badRequest("Refund amount must be greater than zero");
        }

        if (amount.compareTo(available) > 0) {
            throw badRequest(
                "Refund amount exceeds available supplier credit. Available: "
                    + available
            );
        }

        if (request.refundDate() != null && request.refundDate().toLocalDate().isAfter(java.time.LocalDate.now())) {
            throw badRequest("Refund date cannot be in the future");
        }

        UUID refundUuid = UUID.randomUUID();

        Long userId = currentUserService.getCurrentUserId();

        FundType resolvedFund = request.fundType() != null
            ? request.fundType()
            : (request.paymentMethod() == SupplierRefundPaymentMethod.CASH ? FundType.PETTY_CASH : FundType.ACCOUNT);

        try {
            repository.createSupplierRefund(
                refundUuid,
                credit.id(),
                request.paymentMethod().name(),
                resolvedFund.name(),
                amount,
                request.refundDate(),
                clean(request.referenceNumber()),
                clean(request.notes()),
                idempotencyKey,
                userId
            );
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate supplier refund submission");
        }

        cashRegisterService.recordTransactionMovement(
            resolvedFund,
            CashMovementType.IN,
            CashMovementSourceType.SUPPLIER_REFUND,
            refundUuid,
            amount,
            "Refund received from supplier (" + request.paymentMethod().name() + ")"
        );

        BigDecimal newRefunded = refunded.add(amount);
        BigDecimal newAvailable = credit.amount().subtract(newRefunded).subtract(applied);
        String newReturnStatus = newAvailable.compareTo(BigDecimal.ZERO) <= 0
            ? (newRefunded.compareTo(BigDecimal.ZERO) > 0 ? "FULLY_REFUNDED" : "SUPPLIER_CREDITED")
            : "PARTIALLY_REFUNDED";
        repository.updateReturnStatus(credit.purchaseReturnId(), newReturnStatus);

        audit("REFUND", "SUPPLIER_CREDIT", credit.uuid().toString(),
            "Supplier refund recorded (" + request.paymentMethod().name() + " / " + resolvedFund.name() + ")",
            Map.of("refundedAmount", refunded, "availableAmount", available),
            Map.of(
                "refundUuid", refundUuid.toString(),
                "amount", amount,
                "paymentMethod", request.paymentMethod().name(),
                "fundType", resolvedFund.name(),
                "refundedAmount", newRefunded,
                "availableAmount", newAvailable
            ));

        return buildCreditResponse(credit.uuid());
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("PURCHASE_RETURNS.CREATE")
    public SupplierCreditResponse applyCredit(
            UUID creditUuid,
            SupplierCreditApplicationRequest request
    ) {
        SupplierCredit credit = repository
            .findCreditByUuidForUpdate(creditUuid)
            .orElseThrow(() -> notFound("Supplier credit not found"));

        PurchaseInfo originalPurchase = repository
            .findPurchaseForCreditByReturnId(credit.purchaseReturnId())
            .orElseThrow(() -> notFound("Original purchase not found"));

        PurchaseInfo targetPurchase = repository
            .findPurchaseByUuidForUpdateForCredit(request.purchaseUuid())
            .orElseThrow(() -> notFound("Target purchase not found"));

        if (!Objects.equals(
                originalPurchase.supplierId(),
                targetPurchase.supplierId()
        )) {
            throw badRequest(
                "Supplier credit can only be applied to the same supplier"
            );
        }

        if (!"RECEIVED".equals(targetPurchase.status())) {
            throw badRequest(
                "Supplier credit can only be applied to a received purchase"
            );
        }

        BigDecimal amount = money(request.amount());

        BigDecimal refunded = repository.getRefundedAmount(credit.id());
        BigDecimal applied = repository.getAppliedAmount(credit.id());

        BigDecimal availableCredit = credit.amount()
            .subtract(refunded)
            .subtract(applied);

        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw badRequest(
                "Credit application amount must be greater than zero"
            );
        }

        if (amount.compareTo(availableCredit) > 0) {
            throw badRequest(
                "Application amount exceeds available supplier credit"
            );
        }

        BigDecimal paidAmount =
            repository.getPurchasePaidAmount(targetPurchase.id());

        BigDecimal alreadyApplied =
            repository.getPurchaseCreditAppliedAmount(targetPurchase.id());

        BigDecimal outstanding = targetPurchase.grandTotal()
            .subtract(paidAmount)
            .subtract(alreadyApplied);

        if (amount.compareTo(outstanding) > 0) {
            throw badRequest(
                "Application amount exceeds purchase outstanding balance. "
                    + "Outstanding: " + outstanding
            );
        }

        repository.createCreditApplication(
            UUID.randomUUID(),
            credit.id(),
            targetPurchase.id(),
            amount,
            currentUserService.getCurrentUserId()
        );

        BigDecimal newApplied = applied.add(amount);
        BigDecimal newAvailable = credit.amount().subtract(refunded).subtract(newApplied);
        String newReturnStatus = newAvailable.compareTo(BigDecimal.ZERO) <= 0
            ? (refunded.compareTo(BigDecimal.ZERO) > 0 ? "FULLY_REFUNDED" : "SUPPLIER_CREDITED")
            : "PARTIALLY_REFUNDED";
        repository.updateReturnStatus(credit.purchaseReturnId(), newReturnStatus);

        audit("UPDATE", "SUPPLIER_CREDIT", credit.uuid().toString(),
            "Supplier credit applied to purchase " + targetPurchase.purchaseNumber(),
            Map.of("appliedAmount", applied, "availableAmount", availableCredit),
            Map.of(
                "targetPurchaseUuid", targetPurchase.uuid().toString(),
                "amount", amount,
                "appliedAmount", newApplied,
                "availableAmount", newAvailable
            ));

        return buildCreditResponse(credit.uuid());
    }

    private PurchaseReturnResponse buildResponse(
            PurchaseReturn purchaseReturn,
            PurchaseInfo purchase
    ) {
        List<PurchaseReturnProductResponse> products =
            repository.findReturnProducts(purchaseReturn.id())
                .stream()
                .map(product -> new PurchaseReturnProductResponse(
                    product.uuid(),
                    findPurchaseProductUuid(product.purchaseProductId()),
                    product.productId(),
                    product.productCode(),
                    product.productName(),
                    product.quantity(),
                    product.purchasePrice(),
                    product.discountAmount(),
                    product.taxPercent(),
                    product.taxAmount(),
                    product.lineTotal()
                ))
                .toList();

        SupplierCreditResponse creditResponse = repository
            .findCreditByReturnId(purchaseReturn.id())
            .map(credit -> buildCreditResponse(credit.uuid()))
            .orElse(null);

        String supplierName = repository.findSupplierNameById(purchase.supplierId()).orElse(null);

        boolean hasAmount = purchaseReturn.totalReturnAmount() != null
            && purchaseReturn.totalReturnAmount().compareTo(BigDecimal.ZERO) > 0;
        String amountStatus = hasAmount ? "RETURN_AMOUNT_SET" : "RETURN_AMOUNT_PENDING";

        BigDecimal refunded = creditResponse != null ? creditResponse.refundedAmount() : BigDecimal.ZERO;
        BigDecimal applied = creditResponse != null ? creditResponse.appliedAmount() : BigDecimal.ZERO;
        BigDecimal outstanding = creditResponse != null ? creditResponse.availableAmount() : BigDecimal.ZERO;

        String settlementStatus;
        if (!hasAmount) {
            settlementStatus = "PENDING";
        } else if (outstanding.compareTo(BigDecimal.ZERO) <= 0) {
            settlementStatus = refunded.compareTo(BigDecimal.ZERO) > 0 ? "FULLY_REFUNDED" : "SUPPLIER_CREDITED";
        } else if (refunded.compareTo(BigDecimal.ZERO) > 0 || applied.compareTo(BigDecimal.ZERO) > 0) {
            settlementStatus = "PARTIALLY_REFUNDED";
        } else {
            settlementStatus = "PENDING";
        }

        String returnStatus = purchaseReturn.returnStatus() != null
            ? purchaseReturn.returnStatus()
            : (hasAmount ? ("PENDING".equals(settlementStatus) ? "RETURN_AMOUNT_SET" : settlementStatus) : "RETURN_AMOUNT_PENDING");

        List<SupplierRefundResponse> refundHistory = creditResponse != null && creditResponse.refunds() != null
            ? creditResponse.refunds()
            : List.of();

        return new PurchaseReturnResponse(
            purchaseReturn.uuid(),
            purchaseReturn.returnNumber(),
            purchase.uuid(),
            purchase.purchaseNumber(),
            supplierName,
            purchaseReturn.returnDate(),
            purchaseReturn.reason(),
            purchaseReturn.notes(),
            purchaseReturn.subtotal(),
            purchaseReturn.discountTotal(),
            purchaseReturn.taxTotal(),
            purchaseReturn.totalReturnAmount(),
            returnStatus,
            amountStatus,
            settlementStatus,
            refunded,
            applied,
            outstanding,
            products,
            creditResponse,
            refundHistory,
            purchaseReturn.createdAt()
        );
    }

    private SupplierCreditResponse buildCreditResponse(UUID creditUuid) {
        SupplierCredit credit = repository
            .findCreditByUuid(creditUuid)
            .orElseThrow(() -> notFound("Supplier credit not found"));

        BigDecimal refunded = repository.getRefundedAmount(credit.id());
        BigDecimal applied = repository.getAppliedAmount(credit.id());
        BigDecimal available = credit.amount().subtract(refunded).subtract(applied);
        String status = available.compareTo(BigDecimal.ZERO) <= 0
            ? "SETTLED"
            : ((refunded.compareTo(BigDecimal.ZERO) > 0 || applied.compareTo(BigDecimal.ZERO) > 0)
                ? "PARTIALLY_USED"
                : "OPEN");
        List<SupplierRefundResponse> refunds = repository.findRefundsByCreditId(credit.id());

        return new SupplierCreditResponse(
            credit.uuid(),
            findReturnUuid(credit.purchaseReturnId()),
            credit.creditNoteNumber(),
            credit.creditDate(),
            credit.amount(),
            credit.amount(),
            refunded,
            applied,
            available,
            available,
            status,
            refunds
        );
    }

    private void audit(
            String action,
            String entityType,
            String entityId,
            String description,
            Map<String, Object> oldValues,
            Map<String, Object> newValues
    ) {
        if (auditLogService != null) {
            auditLogService.log(action, entityType, entityId, description, oldValues, newValues);
        }
    }

    private BigDecimal allocateAmount(
            BigDecimal originalAmount,
            BigDecimal originalQuantity,
            BigDecimal requestedQuantity,
            BigDecimal previousReturnedAmount,
            boolean finalReturn
    ) {
        if (finalReturn) {
            return money(originalAmount.subtract(previousReturnedAmount));
        }

        return money(
            originalAmount.multiply(requestedQuantity)
                .divide(originalQuantity, 8, ROUNDING)
        );
    }

    private BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, ROUNDING);
    }

    private String clean(String value) {
        return value == null || value.isBlank()
            ? null
            : value.trim();
    }

    private ResponseStatusException notFound(String message) {
        return new ResponseStatusException(
            HttpStatus.NOT_FOUND,
            message
        );
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(
            HttpStatus.BAD_REQUEST,
            message
        );
    }

    /*
     * These three lookup methods are small repository additions.
     * Their SQL implementations are shown in the next section.
     */
    private UUID findPurchaseUuid(Long purchaseId) {
        return repository.findPurchaseUuidById(purchaseId)
            .orElseThrow(() -> notFound("Purchase not found"));
    }

    private UUID findPurchaseProductUuid(Long purchaseProductId) {
        return repository.findPurchaseProductUuidById(purchaseProductId)
            .orElseThrow(() -> notFound("Purchase product not found"));
    }

    private UUID findReturnUuid(Long returnId) {
        return repository.findReturnUuidById(returnId)
            .orElseThrow(() -> notFound("Purchase return not found"));
    }
}