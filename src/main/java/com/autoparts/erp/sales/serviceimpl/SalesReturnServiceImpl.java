
package com.autoparts.erp.sales.serviceimpl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.auth.security.annotation.SalesAccess;
import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.inventory.service.MrpBatchService;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.inventory.service.InventoryService;
import com.autoparts.erp.sales.dto.SalesRefundRequest;
import com.autoparts.erp.sales.dto.SalesRefundResponse;
import com.autoparts.erp.sales.dto.SalesReturnProductRequest;
import com.autoparts.erp.sales.dto.SalesReturnProductResponse;
import com.autoparts.erp.sales.dto.SalesReturnRequest;
import com.autoparts.erp.sales.dto.SalesReturnResponse;
import com.autoparts.erp.sales.enums.PaymentMethod;
import com.autoparts.erp.sales.enums.SalesReturnStatus;
import com.autoparts.erp.sales.enums.SalesStatus;
import com.autoparts.erp.sales.model.Sales;
import com.autoparts.erp.sales.model.SalesProduct;
import com.autoparts.erp.sales.model.SalesRefund;
import com.autoparts.erp.sales.model.SalesReturn;
import com.autoparts.erp.sales.model.SalesReturnProduct;
import com.autoparts.erp.sales.repository.SalesRepository;
import com.autoparts.erp.sales.repository.SalesReturnRepository;
import com.autoparts.erp.sales.service.SalesReturnService;
import com.autoparts.erp.cashregister.service.CashRegisterService;
import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;

@Service
@SalesAccess
public class SalesReturnServiceImpl implements SalesReturnService {

    private static final Logger logger =
            LoggerFactory.getLogger(SalesReturnServiceImpl.class);

    private static final int MONEY_SCALE = 2;

    private static final RoundingMode ROUNDING =
            RoundingMode.HALF_UP;

    private final SalesRepository salesRepository;
    private final SalesReturnRepository returnRepository;
    private final InventoryService inventoryService;
    private final CashRegisterService cashRegisterService;
    private final AuditLogService auditLogService;
    private final CurrentUserService currentUserService;
    private final MrpBatchService mrpBatchService;

    public SalesReturnServiceImpl(
            SalesRepository salesRepository,
            SalesReturnRepository returnRepository,
            InventoryService inventoryService,
            CashRegisterService cashRegisterService,
            AuditLogService auditLogService
    ) {
        this(salesRepository, returnRepository, inventoryService, cashRegisterService, auditLogService, null, null);
    }

    public SalesReturnServiceImpl(
            SalesRepository salesRepository,
            SalesReturnRepository returnRepository,
            InventoryService inventoryService,
            CashRegisterService cashRegisterService,
            AuditLogService auditLogService,
            CurrentUserService currentUserService
    ) {
        this(salesRepository, returnRepository, inventoryService, cashRegisterService, auditLogService, currentUserService, null);
    }

    @Autowired
    public SalesReturnServiceImpl(
            SalesRepository salesRepository,
            SalesReturnRepository returnRepository,
            InventoryService inventoryService,
            CashRegisterService cashRegisterService,
            AuditLogService auditLogService,
            CurrentUserService currentUserService,
            MrpBatchService mrpBatchService
    ) {
        this.salesRepository = salesRepository;
        this.returnRepository = returnRepository;
        this.inventoryService = inventoryService;
        this.cashRegisterService = cashRegisterService;
        this.auditLogService = auditLogService;
        this.currentUserService = currentUserService;
        this.mrpBatchService = mrpBatchService;
    }

    // ---------------------------------------------------------
    // CREATE SALES RETURN
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @Transactional
    @RequiresPermission("SALES_RETURNS.CREATE")
    public SalesReturnResponse createReturn(
            UUID saleUuid,
            SalesReturnRequest request
    ) {

        logger.info(
                "Sales return creation started for sale UUID {}",
                saleUuid
        );

        Sales sale = salesRepository.findByUuidForUpdate(saleUuid)
                .orElseThrow(() ->
                        notFound("Sales invoice not found")
                );

        if (sale.status() != SalesStatus.COMPLETED) {
            throw badRequest(
                    "Only completed sales invoices can be returned"
            );
        }

        if (request.products() == null || request.products().isEmpty()) {
            throw badRequest(
                    "At least one return product is required"
            );
        }

        List<SalesProduct> originalProducts =
                salesRepository.findProductsBySaleId(sale.id());

        SalesReturn salesReturn = new SalesReturn(
                null,
                UUID.randomUUID(),
                sale.id(),
                OffsetDateTime.now(),
                request.reason(),
                request.notes(),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                SalesReturnStatus.ACCEPTED,
                null,
                null
        );

        salesReturn = returnRepository.createReturn(salesReturn);

        Set<UUID> processedSalesProductUuids = new HashSet<>();

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;
        BigDecimal totalReturn = BigDecimal.ZERO;

        for (SalesReturnProductRequest productRequest : request.products()) {

            if (!processedSalesProductUuids.add(
                    productRequest.salesProductUuid())) {

                throw badRequest(
                        "Duplicate sales product in return request"
                );
            }

            SalesProduct originalProduct = originalProducts.stream()
                    .filter(product ->
                            product.uuid().equals(
                                    productRequest.salesProductUuid()
                            )
                    )
                    .findFirst()
                    .orElseThrow(() ->
                            badRequest(
                                    "Product does not belong to this invoice"
                            )
                    );

            BigDecimal requestedQuantity = productRequest.quantity();

            if (requestedQuantity == null
                    || requestedQuantity.compareTo(BigDecimal.ZERO) <= 0) {

                throw badRequest(
                        "Return quantity must be greater than zero"
                );
            }

            List<SalesReturnProduct> previousReturns =
                    returnRepository.findReturnedProductsBySaleProductId(
                            originalProduct.id()
                    );

            BigDecimal previouslyReturnedQuantity =
                    previousReturns.stream()
                            .map(SalesReturnProduct::quantity)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal remainingQuantity =
                    originalProduct.quantity()
                            .subtract(previouslyReturnedQuantity);

            if (requestedQuantity.compareTo(remainingQuantity) > 0) {

                throw badRequest(
                        "Return quantity exceeds the remaining sold quantity for product "
                                + originalProduct.productCode()
                );
            }

            boolean finalReturn =
                    requestedQuantity.compareTo(remainingQuantity) == 0;

            SalesReturnProduct returnProduct =
                    calculateReturnProduct(
                            salesReturn.id(),
                            originalProduct,
                            requestedQuantity,
                            previousReturns,
                            finalReturn
                    );

            returnRepository.createReturnProduct(returnProduct);

            var disposition = productRequest.disposition() != null
                    ? productRequest.disposition()
                    : com.autoparts.erp.sales.enums.ReturnDisposition.RESTOCK;

            returnRepository.updateReturnProductDisposition(
                    salesReturn.id(),
                    originalProduct.id(),
                    disposition.name(),
                    productRequest.conditionNotes(),
                    productRequest.inspectionNotes()
            );

            if (disposition == com.autoparts.erp.sales.enums.ReturnDisposition.RESTOCK) {
                // Restore sellable inventory using the original numeric product ID.
                inventoryService.restoreStockFromSalesReturn(
                        originalProduct.productId(),
                        requestedQuantity,
                        salesReturn.id()
                );

                if (mrpBatchService != null) {
                    mrpBatchService.restoreStock(
                            originalProduct.productId(),
                            requestedQuantity,
                            originalProduct.unitPrice(),
                            "Sales Return"
                    );
                }
            } else {
                // Record quarantine or scrap without increasing sellable inventory.
                inventoryService.recordQuarantineOrScrapReturn(
                        originalProduct.productId(),
                        requestedQuantity,
                        disposition == com.autoparts.erp.sales.enums.ReturnDisposition.SCRAP,
                        salesReturn.id()
                );
            }

            subtotal = subtotal.add(
                    returnProduct.unitPrice().multiply(requestedQuantity)
            );

            discount = discount.add(returnProduct.discountAmount());
            taxable = taxable.add(returnProduct.taxableAmount());
            cgst = cgst.add(returnProduct.cgstAmount());
            sgst = sgst.add(returnProduct.sgstAmount());
            igst = igst.add(returnProduct.igstAmount());
            totalTax = totalTax.add(returnProduct.totalTaxAmount());
            totalReturn = totalReturn.add(returnProduct.lineTotal());
        }

        BigDecimal calculatedTotal = money(totalReturn);
        BigDecimal requestedAgreed = request.agreedReturnAmount() != null
                ? request.agreedReturnAmount()
                : request.returnAmount();
        if (requestedAgreed != null && requestedAgreed.compareTo(BigDecimal.ZERO) <= 0) {
            throw badRequest("Agreed return amount must be greater than zero");
        }
        BigDecimal agreedReturnAmount = money(
                requestedAgreed != null ? requestedAgreed : calculatedTotal
        );
        if (agreedReturnAmount.compareTo(calculatedTotal) > 0) {
            throw badRequest("Agreed return amount cannot exceed calculated eligible return value (" + calculatedTotal + ")");
        }
        BigDecimal adjustmentDiff = money(calculatedTotal.subtract(agreedReturnAmount));
        if (adjustmentDiff.compareTo(BigDecimal.ZERO) != 0
                && (request.amountAdjustmentReason() == null || request.amountAdjustmentReason().isBlank())) {
            throw badRequest("Adjustment reason is required when agreed return amount differs from calculated value");
        }
        SalesReturnStatus initialStatus = SalesReturnStatus.ACCEPTED;

        BigDecimal immediateRefund = money(
                request.immediateRefundAmount() == null ? BigDecimal.ZERO : request.immediateRefundAmount()
        );
        if (immediateRefund.compareTo(BigDecimal.ZERO) < 0 || immediateRefund.compareTo(agreedReturnAmount) > 0) {
            throw badRequest("Immediate refund cannot exceed the agreed return amount");
        }
        if (immediateRefund.compareTo(BigDecimal.ZERO) > 0) {
            var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            boolean canRefund = auth != null && auth.getAuthorities().stream()
                    .anyMatch(a -> "SALES_RETURNS.REFUND".equals(a.getAuthority())
                            || "ROLE_ADMIN".equals(a.getAuthority())
                            || "ROLE_MANAGER".equals(a.getAuthority()));
            if (!canRefund) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing SALES_RETURNS.REFUND permission for immediate refund");
            }
            if (request.refundPaymentMethod() == null) {
                throw badRequest("Refund payment method is required for an immediate refund");
            }
            if (request.refundFundType() == null) {
                throw badRequest("Refund fund type is required for an immediate refund");
            }
        }

        salesReturn = new SalesReturn(
                salesReturn.id(),
                salesReturn.uuid(),
                salesReturn.saleId(),
                salesReturn.returnDate(),
                salesReturn.reason(),
                salesReturn.notes(),
                money(subtotal),
                money(discount),
                money(taxable),
                money(cgst),
                money(sgst),
                money(igst),
                money(totalTax),
                agreedReturnAmount,
                initialStatus,
                salesReturn.createdAt(),
                salesReturn.updatedAt()
        );

        returnRepository.updateReturn(salesReturn);

        // Audit log for sales return creation.
        Map<String, Object> returnAuditData = new HashMap<>();

        returnAuditData.put(
                "returnUuid",
                salesReturn.uuid().toString()
        );
        returnAuditData.put("saleId", sale.id());
        returnAuditData.put("invoiceNumber", sale.invoiceNumber());
        returnAuditData.put("reason", salesReturn.reason());
        returnAuditData.put("status", salesReturn.status().name());
        returnAuditData.put(
                "totalReturnAmount",
                salesReturn.totalReturnAmount()
        );
        returnAuditData.put("calculatedReturnAmount", calculatedTotal);
        returnAuditData.put("amountAdjustmentDifference", adjustmentDiff);
        if (request.amountAdjustmentReason() != null && !request.amountAdjustmentReason().isBlank()) {
            returnAuditData.put("amountAdjustmentReason", request.amountAdjustmentReason().trim());
        }
        returnAuditData.put(
                "productCount",
                request.products().size()
        );

        auditLogService.log(
                "CREATE",
                "SALES_RETURN",
                salesReturn.uuid().toString(),
                "Sales return created and stock processed",
                null,
                returnAuditData
        );

        if (immediateRefund.compareTo(BigDecimal.ZERO) > 0) {
            return recordRefundInternal(
                    salesReturn,
                    sale,
                    new SalesRefundRequest(
                            request.refundPaymentMethod(),
                            immediateRefund,
                            request.refundReferenceNumber(),
                            request.refundNotes(),
                            request.refundFundType(),
                            request.refundDate(),
                            request.refundIdempotencyKey()
                    )
            );
        }

        logger.info(
                "Sales return created. Return UUID: {}, invoice UUID: {}",
                salesReturn.uuid(),
                saleUuid
        );

        return buildResponse(salesReturn, sale);
    }

    @Override
    @Transactional
    @RequiresPermission("SALES_RETURNS.CREATE")
    public SalesReturnResponse setReturnAmount(UUID returnUuid, BigDecimal requestedAmount) {
        if (requestedAmount == null) {
            throw badRequest("Return amount is required");
        }
        BigDecimal amount = money(requestedAmount);
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw badRequest("Return amount must be greater than zero");
        }

        SalesReturn salesReturn = returnRepository.findReturnByUuidForUpdate(returnUuid)
                .orElseThrow(() -> notFound("Sales return not found"));

        BigDecimal refundedAmount = returnRepository.getRefundedAmount(salesReturn.id());
        if (refundedAmount.compareTo(BigDecimal.ZERO) > 0) {
            throw badRequest("Cannot modify return amount after customer refund has been recorded");
        }

        BigDecimal previousAmount = salesReturn.totalReturnAmount() != null
                ? salesReturn.totalReturnAmount()
                : BigDecimal.ZERO;

        SalesReturn updated = new SalesReturn(
                salesReturn.id(),
                salesReturn.uuid(),
                salesReturn.saleId(),
                salesReturn.returnDate(),
                salesReturn.reason(),
                salesReturn.notes(),
                salesReturn.subtotal(),
                salesReturn.discountAmount(),
                salesReturn.taxableAmount(),
                salesReturn.cgstAmount(),
                salesReturn.sgstAmount(),
                salesReturn.igstAmount(),
                salesReturn.totalTaxAmount(),
                amount,
                SalesReturnStatus.RETURN_AMOUNT_SET,
                salesReturn.createdAt(),
                OffsetDateTime.now()
        );
        returnRepository.updateReturn(updated);

        auditLogService.log(
                "UPDATE",
                "SALES_RETURN",
                salesReturn.uuid().toString(),
                "Agreed sales return amount updated",
                Map.of("totalReturnAmount", previousAmount, "status", salesReturn.status().name()),
                Map.of("totalReturnAmount", amount, "status", SalesReturnStatus.RETURN_AMOUNT_SET.name())
        );

        Sales sale = salesRepository.findByUuid(findSaleUuidForReturn(updated))
                .orElseThrow(() -> notFound("Sales invoice not found"));
        return buildResponse(updated, sale);
    }

    @Override
    @Transactional(readOnly = true)
    @RequiresPermission("SALES_RETURNS.VIEW")
    public List<SalesRefundResponse> getRefundHistory(UUID returnUuid) {
        SalesReturn salesReturn = returnRepository.findReturnByUuid(returnUuid)
                .orElseThrow(() -> notFound("Sales return not found"));
        List<SalesRefundResponse> details = returnRepository.findRefundDetailsByReturnId(salesReturn.id());
        if (!details.isEmpty()) {
            return details;
        }
        return returnRepository.findRefundsByReturnId(salesReturn.id()).stream()
                .map(this::toRefundResponse)
                .toList();
    }

    // ---------------------------------------------------------
    // CALCULATE RETURN PRODUCT
    // ---------------------------------------------------------

    private SalesReturnProduct calculateReturnProduct(
            Long returnId,
            SalesProduct original,
            BigDecimal quantity,
            List<SalesReturnProduct> previousReturns,
            boolean finalReturn
    ) {

        BigDecimal originalQuantity = original.quantity();

        BigDecimal unitPrice = original.unitPrice();

        BigDecimal discountAmount = allocateAmount(
                original.discountAmount(),
                originalQuantity,
                quantity,
                previousReturns,
                SalesReturnProduct::discountAmount,
                finalReturn
        );

        BigDecimal taxableAmount = allocateAmount(
                original.taxableAmount(),
                originalQuantity,
                quantity,
                previousReturns,
                SalesReturnProduct::taxableAmount,
                finalReturn
        );

        BigDecimal cgstAmount = allocateAmount(
                original.cgstAmount(),
                originalQuantity,
                quantity,
                previousReturns,
                SalesReturnProduct::cgstAmount,
                finalReturn
        );

        BigDecimal sgstAmount = allocateAmount(
                original.sgstAmount(),
                originalQuantity,
                quantity,
                previousReturns,
                SalesReturnProduct::sgstAmount,
                finalReturn
        );

        BigDecimal igstAmount = allocateAmount(
                original.igstAmount(),
                originalQuantity,
                quantity,
                previousReturns,
                SalesReturnProduct::igstAmount,
                finalReturn
        );

        BigDecimal totalTaxAmount = cgstAmount
                .add(sgstAmount)
                .add(igstAmount);

        BigDecimal lineTotal = taxableAmount.add(totalTaxAmount);

        return new SalesReturnProduct(
                null,
                UUID.randomUUID(),
                returnId,
                original.id(),
                original.productId(),
                original.productUuid(),
                original.uuid(),
                original.productCode(),
                original.productName(),
                quantity,
                original.unit(),
                unitPrice,
                discountAmount,
                taxableAmount,
                original.hsnCode(),
                original.gstRate(),
                original.cgstRate(),
                original.sgstRate(),
                original.igstRate(),
                cgstAmount,
                sgstAmount,
                igstAmount,
                totalTaxAmount,
                lineTotal,
                null
        );
    }

    // ---------------------------------------------------------
    // ALLOCATE ORIGINAL AMOUNTS TO PARTIAL RETURNS
    // ---------------------------------------------------------

    private BigDecimal allocateAmount(
            BigDecimal originalAmount,
            BigDecimal originalQuantity,
            BigDecimal requestedQuantity,
            List<SalesReturnProduct> previousReturns,
            java.util.function.Function<SalesReturnProduct, BigDecimal> getter,
            boolean finalReturn
    ) {

        BigDecimal previousAmount = previousReturns.stream()
                .map(getter)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (finalReturn) {
            return money(originalAmount.subtract(previousAmount));
        }

        return money(
                originalAmount
                        .multiply(requestedQuantity)
                        .divide(
                                originalQuantity,
                                8,
                                ROUNDING
                        )
        );
    }

    // ---------------------------------------------------------
    // FIND RETURNS BY SALES UUID
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    @RequiresPermission("SALES_RETURNS.VIEW")
    public List<SalesReturnResponse> findReturnsBySaleUuid(
            UUID saleUuid
    ) {

        Sales sale = salesRepository.findByUuid(saleUuid)
                .orElseThrow(() ->
                        notFound("Sales invoice not found")
                );

        return returnRepository.findReturnsBySaleId(sale.id())
                .stream()
                .map(salesReturn -> buildResponse(salesReturn, sale))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    @RequiresPermission("SALES_RETURNS.VIEW")
    public com.autoparts.erp.common.dto.PageResponse<SalesReturnResponse> findReturnsPaged(
            String search,
            String status,
            java.time.LocalDate fromDate,
            java.time.LocalDate toDate,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        int offset = com.autoparts.erp.common.util.PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<SalesReturn> rows = returnRepository.findReturnsPaged(search, status, fromDate, toDate, offset, safeSize);
        long total = returnRepository.countReturnsPaged(search, status, fromDate, toDate);

        List<SalesReturnResponse> content = rows.stream()
                .map(ret -> {
                    Sales sale = salesRepository.findByUuid(findSaleUuidForReturn(ret))
                            .orElseThrow(() -> notFound("Sales invoice not found"));
                    return buildResponse(ret, sale);
                })
                .toList();

        return com.autoparts.erp.common.dto.PageResponse.of(content, safePage, safeSize, total);
    }

    // ---------------------------------------------------------
    // FIND RETURN BY UUID
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    @RequiresPermission("SALES_RETURNS.VIEW")
    public SalesReturnResponse findReturnByUuid(UUID returnUuid) {

        SalesReturn salesReturn = returnRepository.findReturnByUuid(returnUuid)
                .orElseThrow(() ->
                        notFound("Sales return not found")
                );

        // This is a read operation. Do not use FOR UPDATE here.
        Sales sale = salesRepository.findByUuid(
                findSaleUuidForReturn(salesReturn)
        ).orElseThrow(() ->
                notFound("Sales invoice not found")
        );

        return buildResponse(salesReturn, sale);
    }

    // ---------------------------------------------------------
    // FIND ORIGINAL SALE UUID FROM RETURN
    // ---------------------------------------------------------

    private UUID findSaleUuidForReturn(SalesReturn salesReturn) {

        return salesRepository.findUuidById(salesReturn.saleId())
                .orElseThrow(() ->
                        notFound("Sales invoice not found")
                );
    }

    // ---------------------------------------------------------
    // RECORD CUSTOMER REFUND
    // ADMIN / MANAGER ONLY
    // ---------------------------------------------------------

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("SALES_RETURNS.REFUND")
    public SalesReturnResponse recordRefund(
            UUID returnUuid,
            SalesRefundRequest request
    ) {
        SalesReturn salesReturn =
                returnRepository.findReturnByUuidForUpdate(returnUuid)
                        .orElseThrow(() ->
                                notFound("Sales return not found")
                        );
        Sales sale = salesRepository.findByUuid(
                findSaleUuidForReturn(salesReturn)
        ).orElseThrow(() ->
                notFound("Sales invoice not found")
        );
        return recordRefundInternal(salesReturn, sale, request);
    }

    private SalesReturnResponse recordRefundInternal(
            SalesReturn salesReturn,
            Sales sale,
            SalesRefundRequest request
    ) {
        String idempotencyKey = request.idempotencyKey() != null && !request.idempotencyKey().isBlank()
                ? request.idempotencyKey().trim()
                : null;
        if (idempotencyKey != null && returnRepository.findRefundByIdempotencyKey(idempotencyKey).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate customer refund submission");
        }

        BigDecimal refundedAmount =
                returnRepository.getRefundedAmount(salesReturn.id());

        BigDecimal refundableAmount =
                salesReturn.totalReturnAmount().subtract(refundedAmount);

        if (request.amount() == null
                || request.amount().compareTo(BigDecimal.ZERO) <= 0) {

            throw badRequest(
                    "Refund amount must be greater than zero"
            );
        }

        if (request.amount().compareTo(refundableAmount) > 0) {

            throw badRequest(
                    "Refund amount exceeds the remaining refundable amount"
            );
        }

        if (request.refundDate() != null && request.refundDate().toLocalDate().isAfter(LocalDate.now())) {
            throw badRequest("Refund date cannot be in the future");
        }

        FundType resolvedFund = request.fundType() != null
                ? request.fundType()
                : (request.paymentMethod() == PaymentMethod.CASH ? FundType.PETTY_CASH : FundType.ACCOUNT);

        Long createdBy = currentUserService != null ? currentUserService.getCurrentUserId() : null;

        SalesRefund refund = new SalesRefund(
                null,
                UUID.randomUUID(),
                salesReturn.id(),
                request.paymentMethod(),
                resolvedFund,
                money(request.amount()),
                request.referenceNumber(),
                request.refundDate() != null ? request.refundDate() : OffsetDateTime.now(),
                request.notes(),
                idempotencyKey,
                createdBy,
                null
        );

        try {
            refund = returnRepository.createRefund(refund);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate customer refund submission");
        }

        cashRegisterService.recordTransactionMovement(
                resolvedFund,
                CashMovementType.OUT,
                CashMovementSourceType.SALES_REFUND,
                refund.uuid(),
                refund.amount(),
                "Sales refund (" + refund.paymentMethod().name() + ") - Return UUID: "
                        + salesReturn.uuid()
        );

        BigDecimal newRefundedAmount =
                refundedAmount.add(refund.amount());

        SalesReturnStatus newStatus =
                newRefundedAmount.compareTo(
                        salesReturn.totalReturnAmount()
                ) >= 0
                        ? SalesReturnStatus.REFUNDED
                        : SalesReturnStatus.PARTIALLY_REFUNDED;

        SalesReturn updatedReturn = new SalesReturn(
                salesReturn.id(),
                salesReturn.uuid(),
                salesReturn.saleId(),
                salesReturn.returnDate(),
                salesReturn.reason(),
                salesReturn.notes(),
                salesReturn.subtotal(),
                salesReturn.discountAmount(),
                salesReturn.taxableAmount(),
                salesReturn.cgstAmount(),
                salesReturn.sgstAmount(),
                salesReturn.igstAmount(),
                salesReturn.totalTaxAmount(),
                salesReturn.totalReturnAmount(),
                newStatus,
                salesReturn.createdAt(),
                OffsetDateTime.now()
        );

        returnRepository.updateReturn(updatedReturn);

        // Audit log for customer refund.
        auditLogService.log(
                "REFUND",
                "SALES_RETURN",
                salesReturn.uuid().toString(),
                "Customer refund recorded",
                Map.of(
                        "previouslyRefundedAmount", refundedAmount,
                        "previousStatus", salesReturn.status().name()
                ),
                Map.of(
                        "refundUuid", refund.uuid().toString(),
                        "refundAmount", refund.amount(),
                        "paymentMethod", refund.paymentMethod().name(),
                        "fundType", resolvedFund.name(),
                        "totalRefundedAmount", newRefundedAmount,
                        "status", newStatus.name()
                )
        );

        logger.info(
                "Refund recorded for return UUID {}. Amount: {}",
                salesReturn.uuid(),
                request.amount()
        );

        return buildResponse(updatedReturn, sale);
    }

    // ---------------------------------------------------------
    // BUILD SALES RETURN RESPONSE
    // ---------------------------------------------------------

    private SalesReturnResponse buildResponse(
            SalesReturn salesReturn,
            Sales sale
    ) {

        List<SalesReturnProductResponse> products =
                returnRepository.findProductsByReturnId(salesReturn.id())
                        .stream()
                        .map(this::toProductResponse)
                        .toList();

        List<SalesRefundResponse> refundResponses =
                returnRepository.findRefundDetailsByReturnId(salesReturn.id());
        if (refundResponses.isEmpty()) {
            List<SalesRefund> refunds =
                    returnRepository.findRefundsByReturnId(salesReturn.id());
            refundResponses = refunds.stream()
                    .map(this::toRefundResponse)
                    .toList();
        }

        BigDecimal refundedAmount =
                returnRepository.getRefundedAmount(salesReturn.id());

        BigDecimal refundableAmount =
                salesReturn.totalReturnAmount().subtract(refundedAmount).max(BigDecimal.ZERO);

        String returnNumber = "SR-%s-%06d".formatted(
                salesReturn.returnDate().toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE),
                salesReturn.id()
        );

        boolean hasAmount = salesReturn.totalReturnAmount() != null
                && salesReturn.totalReturnAmount().compareTo(BigDecimal.ZERO) > 0;
        String amountStatus = hasAmount ? "RETURN_AMOUNT_SET" : "RETURN_AMOUNT_PENDING";
        String settlementStatus = !hasAmount
                ? "PENDING"
                : (refundableAmount.compareTo(BigDecimal.ZERO) <= 0
                    ? "FULLY_REFUNDED"
                    : (refundedAmount.compareTo(BigDecimal.ZERO) > 0 ? "PARTIALLY_REFUNDED" : "PENDING"));

        return new SalesReturnResponse(
                salesReturn.uuid(),
                returnNumber,
                sale.uuid(),
                sale.invoiceNumber(),
                sale.customerName(),
                salesReturn.returnDate(),
                salesReturn.reason(),
                salesReturn.notes(),
                salesReturn.subtotal(),
                salesReturn.discountAmount(),
                salesReturn.taxableAmount(),
                salesReturn.cgstAmount(),
                salesReturn.sgstAmount(),
                salesReturn.igstAmount(),
                salesReturn.totalTaxAmount(),
                salesReturn.totalReturnAmount(),
                refundedAmount,
                refundableAmount,
                salesReturn.status(),
                amountStatus,
                settlementStatus,
                products,
                refundResponses,
                salesReturn.createdAt(),
                salesReturn.updatedAt()
        );
    }

    // ---------------------------------------------------------
    // BUILD RETURN PRODUCT RESPONSE
    // ---------------------------------------------------------

    private SalesReturnProductResponse toProductResponse(
            SalesReturnProduct product
    ) {

        return new SalesReturnProductResponse(
                product.uuid(),
                product.salesProductUuid(),
                product.productUuid(),
                product.productCode(),
                product.productName(),
                product.quantity(),
                product.unit(),
                product.unitPrice(),
                product.discountAmount(),
                product.taxableAmount(),
                product.hsnCode(),
                product.gstRate(),
                product.cgstRate(),
                product.sgstRate(),
                product.igstRate(),
                product.cgstAmount(),
                product.sgstAmount(),
                product.igstAmount(),
                product.totalTaxAmount(),
                product.lineTotal()
        );
    }

    // ---------------------------------------------------------
    // BUILD REFUND RESPONSE
    // ---------------------------------------------------------

    private SalesRefundResponse toRefundResponse(SalesRefund refund) {

        return new SalesRefundResponse(
                refund.uuid(),
                refund.paymentMethod(),
                refund.fundType(),
                refund.amount(),
                refund.referenceNumber(),
                refund.refundDate(),
                refund.notes(),
                refund.createdAt()
        );
    }

    // ---------------------------------------------------------
    // MONEY ROUNDING
    // ---------------------------------------------------------

    private BigDecimal money(BigDecimal value) {

        return value.setScale(MONEY_SCALE, ROUNDING);
    }

    // ---------------------------------------------------------
    // BAD REQUEST EXCEPTION
    // ---------------------------------------------------------

    private ResponseStatusException badRequest(String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    // ---------------------------------------------------------
    // NOT FOUND EXCEPTION
    // ---------------------------------------------------------

    private ResponseStatusException notFound(String message) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                message
        );
    }
}
