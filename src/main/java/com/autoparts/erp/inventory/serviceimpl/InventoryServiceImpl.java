
package com.autoparts.erp.inventory.serviceimpl;

import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.AuthenticatedUser;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.auth.security.annotation.SalesAccess;
import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.common.util.PaginationUtils;
import com.autoparts.erp.common.exception.ApiException;
import com.autoparts.erp.inventory.dto.InventoryMovementResponse;
import com.autoparts.erp.inventory.dto.InventoryPageResponse;
import com.autoparts.erp.inventory.dto.InventoryStockResponse;
import com.autoparts.erp.inventory.dto.StockAdjustmentRequest;
import com.autoparts.erp.inventory.dto.StockVelocityResponse;
import com.autoparts.erp.inventory.enums.InventoryMovementType;
import com.autoparts.erp.inventory.enums.InventoryReferenceType;
import com.autoparts.erp.inventory.exception.InventoryErrorCode;
import com.autoparts.erp.inventory.model.InventoryMovement;
import com.autoparts.erp.inventory.model.InventoryStock;
import com.autoparts.erp.inventory.repository.InventoryRepository;
import com.autoparts.erp.inventory.service.InventoryService;
import com.autoparts.erp.inventory.service.MrpBatchService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.autoparts.erp.inventory.dto.VelocityThresholdSettings;
import com.autoparts.erp.inventory.dto.VelocityThresholdUpdateRequest;
import com.autoparts.erp.inventory.dto.InventorySummaryResponse;

import com.autoparts.erp.inventory.dto.BatchStockAdjustmentRequest;
import com.autoparts.erp.inventory.dto.BatchStockReconciliationRequest;
import com.autoparts.erp.inventory.dto.StockReconciliationRequest;
@Service
@Transactional(readOnly = true)
public class InventoryServiceImpl implements InventoryService {

    private static final Logger log =
            LoggerFactory.getLogger(InventoryServiceImpl.class);

    private final InventoryRepository repository;
    private final AuditLogService auditLogService;
    private final ZoneId businessZone;
    private final MrpBatchService mrpBatchService;

    public InventoryServiceImpl(
            InventoryRepository repository,
            AuditLogService auditLogService
    ) {
        this(repository, auditLogService, "Asia/Kolkata", null);
    }

    public InventoryServiceImpl(
            InventoryRepository repository,
            AuditLogService auditLogService,
            String businessTimeZone
    ) {
        this(repository, auditLogService, businessTimeZone, null);
    }

    @Autowired
    public InventoryServiceImpl(
            InventoryRepository repository,
            AuditLogService auditLogService,
            @Value("${app.business.time-zone:Asia/Kolkata}") String businessTimeZone,
            MrpBatchService mrpBatchService
    ) {
        this.repository = repository;
        this.auditLogService = auditLogService;
        this.businessZone = ZoneId.of(businessTimeZone);
        this.mrpBatchService = mrpBatchService;
    }

    @Override
    @RequiresPermission("INVENTORY.VIEW")
    public VelocityThresholdSettings getVelocityThresholdSettings() {
        return repository.getVelocityThresholdSettings();
    }

    @Override
    @Transactional
    @RequiresPermission("INVENTORY.ADJUST")
    public VelocityThresholdSettings updateVelocityThresholdSettings(
            VelocityThresholdUpdateRequest request) {
        if (request.fastDailyDemandThreshold().compareTo(request.mediumDailyDemandThreshold()) <= 0
                || request.fastMinimumUnits() <= request.mediumMinimumUnits()
                || request.fastSellingDays() < request.mediumSellingDays()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Fast thresholds must be stricter than Medium thresholds (selling days may be equal). ");
        }
        return repository.updateVelocityThresholdSettings(request);
    }

    // ---------------------------------------------------------
    // INCREASE STOCK - PURCHASE RECEIPT
    // ADMIN / MANAGER
    // ---------------------------------------------------------

    @Override
    @Transactional
    @AdminOrManager
    public InventoryStock increaseStock(
            Long productId,
            BigDecimal quantity,
            Long purchaseId
    ) {

        validateStockQuantity(quantity);

        InventoryStock stock = getStockForUpdate(productId);

        return applyStockChange(
                stock,
                quantity,
                InventoryMovementType.PURCHASE_RECEIPT,
                InventoryReferenceType.PURCHASE,
                purchaseId,
                "Stock received from purchase"
        );
    }

    // ---------------------------------------------------------
    // DECREASE STOCK - SALES
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @Transactional
    @SalesAccess
    public InventoryStock decreaseStock(
            Long productId,
            BigDecimal quantity,
            Long saleId
    ) {

        validateStockQuantity(quantity);

        InventoryStock stock = getStockForUpdate(productId);

        return applyStockChange(
                stock,
                quantity.negate(),
                InventoryMovementType.SALE,
                InventoryReferenceType.SALE,
                saleId,
                "Stock reduced through sales invoice"
        );
    }

    // ---------------------------------------------------------
    // INITIALIZE OPENING STOCK
    // ADMIN / MANAGER
    // ---------------------------------------------------------

    @Override
    @Transactional
    @AdminOrManager
    public InventoryStock initializeOpeningStock(
            Long productId,
            BigDecimal quantity
    ) {

        validateStockQuantity(quantity);

        InventoryStock stock = getStockForUpdate(productId);

        if (stock.quantity().compareTo(BigDecimal.ZERO) != 0) {
            throw new IllegalStateException(
                    "Opening stock can only be initialized for an empty product"
            );
        }

        InventoryStock updated = applyStockChange(
                stock,
                quantity,
                InventoryMovementType.OPENING_STOCK,
                InventoryReferenceType.OPENING_STOCK,
                productId,
                "Initial product stock"
        );
        if (mrpBatchService != null) {
            mrpBatchService.restoreStock(productId, quantity, null, "Opening Stock");
        }
        return updated;
    }

    // ---------------------------------------------------------
    // GET CURRENT STOCK
    // ALL AUTHENTICATED USERS
    // ---------------------------------------------------------

    @Override
    @AuthenticatedUser
    public InventoryStock getCurrentStock(Long productId) {

        return repository.findStockById(productId)
                .orElseThrow(() ->
                        new ApiException(
                                InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND
                        )
                );
    }

    // ---------------------------------------------------------
    // FIND STOCK BY PRODUCT UUID
    // ALL AUTHENTICATED USERS
    // ---------------------------------------------------------

    @Override
    @AuthenticatedUser
    @RequiresPermission("INVENTORY.VIEW")
    public InventoryStockResponse findStockByProductUuid(
            UUID productUuid
    ) {

        InventoryStock stock = repository.findStockByUuid(productUuid)
                .orElseThrow(() ->
                        new ApiException(
                                InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND
                        )
                );

        return toStockResponse(stock);
    }

    // ---------------------------------------------------------
    // FIND ALL STOCK
    // ALL AUTHENTICATED USERS
    // ---------------------------------------------------------

    @Override
    @AuthenticatedUser
    @RequiresPermission("INVENTORY.VIEW")
    public List<InventoryStockResponse> findAllStock() {

        return repository.findAllStock()
                .stream()
                .map(this::toStockResponse)
                .toList();
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("INVENTORY.VIEW")
    public InventorySummaryResponse getInventorySummary() {
        return repository.getInventorySummary();
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("INVENTORY.VIEW")
    public PageResponse<InventoryStockResponse> findStockPaged(
            int page,
            int size,
            String search,
            String sortBy,
            String sortDir
    ) {
        return findStockPaged(page, size, search, null, sortBy, sortDir);
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("INVENTORY.VIEW")
    public PageResponse<InventoryStockResponse> findStockPaged(
            int page,
            int size,
            String search,
            String stockStatus,
            String sortBy,
            String sortDir
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        int offset = PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<InventoryStockResponse> content = repository.findStockPaged(
                offset,
                safeSize,
                search,
                stockStatus,
                sortBy,
                sortDir
        ).stream().map(this::toStockResponse).toList();

        long total = repository.countStockPaged(search, stockStatus);
        return PageResponse.of(content, safePage, safeSize, total);
    }

    // ---------------------------------------------------------
    // FIND LOW STOCK
    // ALL AUTHENTICATED USERS
    // ---------------------------------------------------------

    @Override
    @AuthenticatedUser
    @RequiresPermission("INVENTORY.VIEW")
    public List<InventoryStockResponse> findLowStock() {

        return repository.findLowStock()
                .stream()
                .map(this::toStockResponse)
                .toList();
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("INVENTORY.VIEW")
    public PageResponse<InventoryStockResponse> findLowStockPaged(
            int page,
            int size,
            String search,
            String sortBy,
            String sortDir
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        int offset = PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<InventoryStockResponse> content = repository.findLowStockPaged(
                offset,
                safeSize,
                search,
                sortBy,
                sortDir
        ).stream().map(this::toStockResponse).toList();

        long total = repository.countLowStockPaged(search);
        return PageResponse.of(content, safePage, safeSize, total);
    }

    // ---------------------------------------------------------
    // FIND INVENTORY MOVEMENTS
    // ALL AUTHENTICATED USERS
    // ---------------------------------------------------------

    @Override
    @AuthenticatedUser
    @RequiresPermission("INVENTORY.VIEW")
    public InventoryPageResponse<InventoryMovementResponse> findMovements(
            UUID productUuid,
            InventoryMovementType movementType,
            LocalDate fromDate,
            LocalDate toDate,
            String search,
            int page,
            int size
    ) {

        validatePagination(page, size);

        if (fromDate != null && toDate != null
                && fromDate.isAfter(toDate)) {

            throw new ApiException(
                    InventoryErrorCode.INVALID_INVENTORY_DATE_RANGE
            );
        }

        int offset = Math.multiplyExact(page, size);

        List<InventoryMovementResponse> movements =
                repository.findMovements(
                                productUuid,
                                movementType,
                                fromDate,
                                toDate,
                                search,
                                size,
                                offset
                        )
                        .stream()
                        .map(this::toMovementResponse)
                        .toList();

        long totalElements = repository.countMovements(
                productUuid,
                movementType,
                fromDate,
                toDate,
                search
        );

        int totalPages = totalElements == 0
                ? 0
                : (int) Math.ceil((double) totalElements / size);

        return new InventoryPageResponse<>(
                movements,
                page,
                size,
                totalElements,
                totalPages,
                page == 0,
                totalPages == 0 || page >= totalPages - 1
        );
    }

    // ---------------------------------------------------------
    // MANUAL STOCK ADJUSTMENT
    // ADMIN / MANAGER
    // ---------------------------------------------------------

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("INVENTORY.ADJUST")
    public InventoryStockResponse adjustStock(
            UUID productUuid,
            StockAdjustmentRequest request
    ) {

        BigDecimal quantityChange = request.quantityChange();

        if (quantityChange == null) {
            throw new ApiException(
                    InventoryErrorCode.INVALID_STOCK_QUANTITY
            );
        }

        if (quantityChange.compareTo(BigDecimal.ZERO) == 0) {
            throw new ApiException(
                    InventoryErrorCode.INVALID_STOCK_ADJUSTMENT
            );
        }

        if (request.reason() == null || request.reason().isBlank()) {
            throw new ApiException(
                    InventoryErrorCode.INVALID_STOCK_ADJUSTMENT
            );
        }

        if (mrpBatchService != null) {
            UUID targetBatchUuid = request.batchUuid();
            if (targetBatchUuid == null) {
                var productBatches = mrpBatchService.getProductBatches(productUuid).batches().stream()
                        .filter(b -> !"INACTIVE".equalsIgnoreCase(b.status()))
                        .toList();
                if (productBatches.size() != 1) {
                    throw new ApiException(InventoryErrorCode.MRP_BATCH_REQUIRED);
                }
                targetBatchUuid = productBatches.get(0).uuid();
            }
            String adjustmentType = quantityChange.compareTo(BigDecimal.ZERO) > 0 ? "INCREASE" : "DECREASE";
            return mrpBatchService.adjustBatchStock(
                    targetBatchUuid,
                    new BatchStockAdjustmentRequest(
                            adjustmentType,
                            quantityChange.abs(),
                            request.reason(),
                            request.notes(),
                            productUuid
                    )
            ).productStock();
        }

        String reason = request.reason().trim();

        String notes = request.notes() == null
                || request.notes().isBlank()
                ? null
                : request.notes().trim();

        InventoryStock stock = repository
                .findStockByUuidForUpdate(productUuid)
                .orElseThrow(() ->
                        new ApiException(
                                InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND
                        )
                );

        validateStockQuantity(quantityChange.abs());

        UUID adjustmentUuid = UUID.randomUUID();

        Long adjustmentId = repository.createAdjustment(
                adjustmentUuid,
                reason,
                notes
        );

        InventoryStock updatedStock = applyStockChange(
                stock,
                quantityChange,
                InventoryMovementType.ADJUSTMENT,
                InventoryReferenceType.ADJUSTMENT,
                adjustmentId,
                reason
        );

        // Audit manual inventory adjustment.
        auditLogService.log(
                "ADJUST",
                "INVENTORY",
                updatedStock.productCode(),
                "Manual inventory stock adjustment",
                Map.of(
                        "productUuid", productUuid.toString(),
                        "productCode", stock.productCode(),
                        "quantity", stock.quantity()
                ),
                Map.of(
                        "adjustmentUuid", adjustmentUuid.toString(),
                        "reason", reason,
                        "quantityChange", quantityChange,
                        "quantityBefore", stock.quantity(),
                        "quantityAfter", updatedStock.quantity()
                )
        );

        log.info(
                "Inventory stock adjusted. Product UUID: {}, Adjustment UUID: {}, Change: {}, Before: {}, After: {}",
                productUuid,
                adjustmentUuid,
                quantityChange,
                stock.quantity(),
                updatedStock.quantity()
        );

        return toStockResponse(updatedStock);
    }

    // ---------------------------------------------------------
    // GET STOCK FOR UPDATE
    // ---------------------------------------------------------

    private InventoryStock getStockForUpdate(Long productId) {

        return repository.findStockByIdForUpdate(productId)
                .orElseThrow(() ->
                        new ApiException(
                                InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND
                        )
                );
    }

    // ---------------------------------------------------------
    // APPLY STOCK CHANGE
    // ---------------------------------------------------------

    private InventoryStock applyStockChange(
            InventoryStock stock,
            BigDecimal quantityChange,
            InventoryMovementType movementType,
            InventoryReferenceType referenceType,
            Long referenceId,
            String notes
    ) {

        BigDecimal quantityBefore = stock.quantity();

        BigDecimal quantityAfter = quantityBefore.add(quantityChange);

        if (quantityAfter.compareTo(BigDecimal.ZERO) < 0) {

            log.warn(
                    "Insufficient stock for product ID {}. Available: {}, change: {}",
                    stock.productId(),
                    quantityBefore,
                    quantityChange
            );

            throw new ApiException(
                    InventoryErrorCode.INSUFFICIENT_STOCK
            );
        }

        repository.updateProductQuantity(
                stock.productId(),
                quantityAfter
        );

        repository.createMovement(
                UUID.randomUUID(),
                stock.productId(),
                movementType,
                referenceType,
                referenceId,
                quantityChange,
                quantityBefore,
                quantityAfter,
                notes
        );

        log.info(
                "Stock changed. Product ID: {}, movement: {}, change: {}, before: {}, after: {}",
                stock.productId(),
                movementType,
                quantityChange,
                quantityBefore,
                quantityAfter
        );

        return new InventoryStock(
                stock.productId(),
                stock.productUuid(),
                stock.productCode(),
                stock.partNo(),
                stock.productName(),
                quantityAfter,
                stock.minimumStock(),
                stock.unit()
        );
    }

    // ---------------------------------------------------------
    // VALIDATE STOCK QUANTITY
    // ---------------------------------------------------------

    private void validateStockQuantity(BigDecimal quantity) {

        if (quantity == null
                || quantity.compareTo(BigDecimal.ZERO) <= 0) {

            throw new ApiException(
                    InventoryErrorCode.INVALID_STOCK_QUANTITY
            );
        }
    }

    // ---------------------------------------------------------
    // BUILD STOCK RESPONSE
    // ---------------------------------------------------------

    private InventoryStockResponse toStockResponse(
            InventoryStock stock
    ) {

        return new InventoryStockResponse(
                stock.productUuid(),
                stock.productCode(),
                stock.partNo(),
                stock.productName(),
                stock.quantity(),
                stock.minimumStock(),
                stock.unit(),
                stock.quantity().compareTo(stock.minimumStock()) <= 0,
                stock.brandName(),
                stock.categoryName(),
                stock.activeMrpBatchCount()
        );
    }

    // ---------------------------------------------------------
    // BUILD MOVEMENT RESPONSE
    // ---------------------------------------------------------

    private InventoryMovementResponse toMovementResponse(
            InventoryMovement movement
    ) {

        return new InventoryMovementResponse(
                movement.uuid(),
                movement.productUuid(),
                movement.productCode(),
                movement.productName(),
                movement.movementType(),
                movement.referenceType(),
                movement.referenceId(),
                movement.quantityChange(),
                movement.quantityBefore(),
                movement.quantityAfter(),
                movement.notes(),
                movement.createdAt()
        );
    }

    // ---------------------------------------------------------
    // VALIDATE PAGINATION
    // ---------------------------------------------------------

    private void validatePagination(int page, int size) {

        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(
                    InventoryErrorCode.INVALID_INVENTORY_PAGINATION
            );
        }

        try {
            Math.multiplyExact(page, size);

        } catch (ArithmeticException exception) {

            throw new ApiException(
                    InventoryErrorCode.INVALID_INVENTORY_PAGINATION
            );
        }
    }

    // ---------------------------------------------------------
    // RESTORE STOCK FROM SALES RETURN
    // ADMIN / MANAGER
    // ---------------------------------------------------------

    @Override
    @Transactional
    @SalesAccess
    public InventoryStock restoreStockFromSalesReturn(
            Long productId,
            BigDecimal quantity,
            Long salesReturnId
    ) {
        validateStockQuantity(quantity);

        InventoryStock stock = getStockForUpdate(productId);

        return applyStockChange(
                stock,
                quantity,
                InventoryMovementType.SALES_RETURN,
                InventoryReferenceType.SALES_RETURN,
                salesReturnId,
                "Stock restored from sales return"
        );
    }

    @Override
    @Transactional
    @SalesAccess
    public InventoryStock restoreStockFromSalesCancellation(
            Long productId,
            BigDecimal quantity,
            Long cancellationId,
            String invoiceNumber
    ) {
        validateStockQuantity(quantity);

        InventoryStock stock = getStockForUpdate(productId);

        String notes = invoiceNumber != null && !invoiceNumber.isBlank()
                ? "Stock restored from invoice cancellation " + invoiceNumber
                : "Stock restored from sales invoice cancellation";

        return applyStockChange(
                stock,
                quantity,
                InventoryMovementType.SALES_CANCELLATION,
                InventoryReferenceType.SALE_CANCELLATION,
                cancellationId,
                notes
        );
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("INVENTORY.VIEW")
    public InventoryMovementResponse findMovementByUuid(UUID movementUuid) {
        InventoryMovement movement = repository.findMovementByUuid(movementUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND));
        return toMovementResponse(movement);
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("INVENTORY.RECONCILE")
    public InventoryStockResponse reconcileStock(
            UUID productUuid,
            StockReconciliationRequest request
    ) {
        if (request == null || request.physicalQuantity() == null || request.physicalQuantity().compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(InventoryErrorCode.INVALID_STOCK_QUANTITY);
        }
        if (request.reason() == null || request.reason().isBlank()) {
            throw new ApiException(InventoryErrorCode.INVALID_STOCK_ADJUSTMENT);
        }

        if (mrpBatchService != null) {
            UUID targetBatchUuid = request.batchUuid();
            if (targetBatchUuid == null) {
                var productBatches = mrpBatchService.getProductBatches(productUuid).batches().stream()
                        .filter(b -> !"INACTIVE".equalsIgnoreCase(b.status()))
                        .toList();
                if (productBatches.size() != 1) {
                    throw new ApiException(InventoryErrorCode.MRP_BATCH_REQUIRED);
                }
                targetBatchUuid = productBatches.get(0).uuid();
            }
            return mrpBatchService.reconcileBatchStock(
                    targetBatchUuid,
                    new BatchStockReconciliationRequest(
                            request.physicalQuantity(),
                            request.reason(),
                            request.notes(),
                            productUuid
                    )
            ).productStock();
        }

        InventoryStock stock = repository.findStockByUuidForUpdate(productUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND));

        BigDecimal systemQty = stock.quantity();
        BigDecimal physicalQty = request.physicalQuantity();
        validateStockQuantity(physicalQty.compareTo(BigDecimal.ZERO) == 0 ? BigDecimal.ONE : physicalQty);

        BigDecimal delta = physicalQty.subtract(systemQty);
        if (delta.compareTo(BigDecimal.ZERO) == 0) {
            return toStockResponse(stock);
        }

        String reason = request.reason().trim();
        String notes = request.notes() != null && !request.notes().isBlank() ? request.notes().trim() : null;
        Long adjustmentId = repository.createAdjustment(UUID.randomUUID(), "RECONCILIATION: " + reason, notes);

        InventoryStock updated = applyStockChange(
                stock,
                delta,
                InventoryMovementType.RECONCILIATION,
                InventoryReferenceType.RECONCILIATION,
                adjustmentId,
                "Physical reconciliation (" + reason + "): system=" + systemQty + ", counted=" + physicalQty
        );

        auditLogService.log(
                "RECONCILE",
                "INVENTORY",
                stock.productCode(),
                "Stock reconciled: " + reason,
                Map.of("quantity", systemQty),
                Map.of("quantity", updated.quantity(), "physicalCount", physicalQty, "delta", delta)
        );

        return toStockResponse(updated);
    }

    @Override
    @Transactional
    @SalesAccess
    public void recordQuarantineOrScrapReturn(Long productId, BigDecimal quantity, boolean scrap, Long salesReturnId) {
        validateStockQuantity(quantity);
        getStockForUpdate(productId);
        repository.addQuarantineOrScrapQuantity(productId, quantity, scrap);
        auditLogService.log(
                scrap ? "SCRAP_RETURN" : "QUARANTINE_RETURN",
                "INVENTORY",
                String.valueOf(productId),
                (scrap ? "Scrap" : "Quarantine") + " quantity recorded from sales return " + salesReturnId,
                null,
                Map.of("productId", productId, "quantity", quantity, "salesReturnId", salesReturnId)
        );
    }

    @Override
    @RequiresPermission("INVENTORY.VIEW")
    public StockVelocityResponse getStockVelocity(
            LocalDate fromDate,
            LocalDate toDate,
            String search,
            UUID categoryUuid,
            UUID brandUuid,
            Boolean active,
            String stockStatus,
            String movementType,
            String sortBy,
            int page,
            int size,
            boolean exportAll
    ) {
        LocalDate today = LocalDate.now(businessZone);
        LocalDate effectiveTo = toDate != null ? toDate : today;
        LocalDate effectiveFrom = fromDate != null ? fromDate : effectiveTo.minusDays(29);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fromDate must be before or equal to toDate");
        }

        long periodDays = Math.max(1L, ChronoUnit.DAYS.between(effectiveFrom, effectiveTo) + 1L);
        LocalDate prevTo = effectiveFrom.minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(periodDays - 1);

        OffsetDateTime fromTs = effectiveFrom.atStartOfDay(businessZone).toOffsetDateTime();
        OffsetDateTime toTs = effectiveTo.plusDays(1).atStartOfDay(businessZone).toOffsetDateTime();
        OffsetDateTime prevFromTs = prevFrom.atStartOfDay(businessZone).toOffsetDateTime();
        OffsetDateTime prevToTs = prevTo.plusDays(1).atStartOfDay(businessZone).toOffsetDateTime();

        int safePage = exportAll ? 0 : Math.max(0, page);
        int safeSize = exportAll ? 5000 : (size <= 0 ? 20 : Math.min(size, 100));
        String cleanSearch = search != null && !search.isBlank() ? search.trim() : null;

        return repository.getStockVelocity(
                effectiveFrom,
                effectiveTo,
                fromTs,
                toTs,
                prevFrom,
                prevTo,
                prevFromTs,
                prevToTs,
                periodDays,
                businessZone.getId(),
                cleanSearch,
                categoryUuid,
                brandUuid,
                active,
                stockStatus,
                movementType,
                sortBy,
                safePage,
                safeSize,
                exportAll
        );
    }

    @Override
    @RequiresPermission("INVENTORY.VIEW")
    public StockVelocityResponse.ProductVelocityDetailResponse getProductVelocityDetail(
            UUID productUuid,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        if (productUuid == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "productUuid is required");
        }
        LocalDate today = LocalDate.now(businessZone);
        LocalDate effectiveTo = toDate != null ? toDate : today;
        LocalDate effectiveFrom = fromDate != null ? fromDate : effectiveTo.minusDays(29);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fromDate must be before or equal to toDate");
        }

        long periodDays = Math.max(1L, ChronoUnit.DAYS.between(effectiveFrom, effectiveTo) + 1L);
        LocalDate prevTo = effectiveFrom.minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(periodDays - 1);

        OffsetDateTime fromTs = effectiveFrom.atStartOfDay(businessZone).toOffsetDateTime();
        OffsetDateTime toTs = effectiveTo.plusDays(1).atStartOfDay(businessZone).toOffsetDateTime();
        OffsetDateTime prevFromTs = prevFrom.atStartOfDay(businessZone).toOffsetDateTime();
        OffsetDateTime prevToTs = prevTo.plusDays(1).atStartOfDay(businessZone).toOffsetDateTime();

        return repository.getProductVelocityDetail(
                productUuid,
                effectiveFrom,
                effectiveTo,
                fromTs,
                toTs,
                prevFrom,
                prevTo,
                prevFromTs,
                prevToTs,
                periodDays,
                businessZone.getId()
        ).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
    }

    @Override
    @RequiresPermission("INVENTORY.VIEW")
    public StockVelocityResponse.ProductProcurementResponse getProductProcurementIntelligence(
            UUID productUuid,
            LocalDate fromDate,
            LocalDate toDate,
            UUID supplierUuid,
            String search,
            String sortBy,
            int page,
            int size,
            boolean exportAll
    ) {
        if (productUuid == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "productUuid is required");
        }
        LocalDate today = LocalDate.now(businessZone);
        LocalDate effectiveTo = toDate != null ? toDate : today;
        LocalDate effectiveFrom = fromDate != null ? fromDate : effectiveTo.minusMonths(12);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fromDate must be before or equal to toDate");
        }
        int safePage = exportAll ? 0 : Math.max(0, page);
        int safeSize = exportAll ? 5000 : (size <= 0 ? 10 : Math.min(size, 100));
        String cleanSearch = search != null && !search.isBlank() ? search.trim() : null;

        return repository.getProductProcurementIntelligence(
                productUuid,
                effectiveFrom,
                effectiveTo,
                supplierUuid,
                cleanSearch,
                sortBy,
                safePage,
                safeSize,
                exportAll
        ).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
    }

    @Override
    @RequiresPermission("INVENTORY.VIEW")
    public StockVelocityResponse.SupplierProductMatrixResponse getSupplierProductMatrix(
            LocalDate fromDate,
            LocalDate toDate,
            UUID supplierUuid,
            UUID productUuid,
            UUID brandUuid,
            UUID categoryUuid,
            String search,
            String sortBy,
            int page,
            int size
    ) {
        LocalDate today = LocalDate.now(businessZone);
        LocalDate effectiveTo = toDate != null ? toDate : today;
        LocalDate effectiveFrom = fromDate != null ? fromDate : effectiveTo.minusMonths(12);
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fromDate must be before or equal to toDate");
        }
        int safePage = Math.max(0, page);
        int safeSize = size <= 0 ? 20 : Math.min(size, 100);
        String cleanSearch = search != null && !search.isBlank() ? search.trim() : null;

        return repository.getSupplierProductMatrix(
                effectiveFrom,
                effectiveTo,
                supplierUuid,
                productUuid,
                brandUuid,
                categoryUuid,
                cleanSearch,
                sortBy,
                safePage,
                safeSize
        );
    }
}
