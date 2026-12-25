package com.autoparts.erp.inventory.service;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.common.exception.ApiException;
import com.autoparts.erp.inventory.dto.BatchStockAdjustmentRequest;
import com.autoparts.erp.inventory.dto.BatchStockOperationResponse;
import com.autoparts.erp.inventory.dto.BatchStockReconciliationRequest;
import com.autoparts.erp.inventory.dto.InventoryStockResponse;
import com.autoparts.erp.inventory.dto.ProductBatchReconciliationRequest;
import com.autoparts.erp.inventory.dto.ProductMrpBatchesResponse;
import com.autoparts.erp.inventory.enums.InventoryMovementType;
import com.autoparts.erp.inventory.enums.InventoryReferenceType;
import com.autoparts.erp.inventory.exception.InventoryErrorCode;
import com.autoparts.erp.inventory.model.InventoryStock;
import com.autoparts.erp.inventory.repository.InventoryRepository;
import com.autoparts.erp.inventory.repository.MrpBatchRepository;
import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.inventory.repository.MrpBatchRepository.ActiveBatchRow;
import com.autoparts.erp.inventory.repository.MrpBatchRepository.LockedBatch;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Maintains stock-backed MRP batches per product so only MRPs with remaining
 * on-hand inventory are marked ACTIVE and offered in sales billing.
 */
@Service
public class MrpBatchService {

    public record ActiveMrpView(
            BigDecimal mrp,
            BigDecimal salesPercentage,
            LocalDate lastPurchaseDate,
            BigDecimal qtyRemaining,
            String lastSupplierName,
            String status
    ) {}

    public record MrpBatchResponse(
            UUID uuid,
            UUID productUuid,
            String productCode,
            String partNo,
            String productName,
            String brandName,
            String unit,
            BigDecimal mrp,
            BigDecimal purchaseRate,
            BigDecimal salesPercentage,
            String lastSupplierName,
            LocalDate lastPurchaseDate,
            BigDecimal qtyReceived,
            BigDecimal qtyRemaining,
            String status,
            Instant updatedAt
    ) {}

    public record MrpBatchSummary(
            long activeCount,
            long exhaustedCount,
            long inactiveCount,
            BigDecimal totalActiveQty,
            BigDecimal totalActiveValue
    ) {}

    private final MrpBatchRepository repository;
    private final AuditLogService auditLogService;
    private final InventoryRepository inventoryRepository;

    public MrpBatchService(
            MrpBatchRepository repository,
            AuditLogService auditLogService
    ) {
        this(repository, auditLogService, null);
    }

    @Autowired
    public MrpBatchService(
            MrpBatchRepository repository,
            AuditLogService auditLogService,
            InventoryRepository inventoryRepository
    ) {
        this.repository = repository;
        this.auditLogService = auditLogService;
        this.inventoryRepository = inventoryRepository;
    }

    @Transactional
    public void recordPurchaseReceipt(
            Long productId,
            BigDecimal rawMrp,
            BigDecimal purchasePrice,
            BigDecimal purchasePercentage,
            BigDecimal salesPercentage,
            BigDecimal qty,
            String supplierName,
            LocalDate purchaseDate,
            Long purchaseId
    ) {
        if (productId == null || qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        BigDecimal mrp = resolveEffectiveMrp(productId, rawMrp, purchasePrice, purchasePercentage);
        if (mrp == null || mrp.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        String resolvedSupplier = supplierName;
        if ((resolvedSupplier == null || resolvedSupplier.isBlank()) && purchaseId != null) {
            resolvedSupplier = repository.findPurchaseSupplierName(purchaseId).orElse("Supplier");
        }
        String finalSupplier = resolvedSupplier != null && !resolvedSupplier.isBlank()
                ? resolvedSupplier.trim()
                : "Supplier";

        repository.upsertReceiptBatch(
                productId,
                mrp,
                purchasePrice,
                salesPercentage,
                finalSupplier,
                purchaseDate != null ? purchaseDate : LocalDate.now(),
                purchaseId,
                qty
        );
    }

    @Transactional
    public void consumePurchaseReturn(Long productId, BigDecimal quantity, Long purchaseProductId) {
        BigDecimal preferredMrp = purchaseProductId != null
                ? repository.findPurchaseProductResolvedMrp(purchaseProductId).orElse(null)
                : null;
        consumeStock(productId, quantity, preferredMrp);
    }

    @Transactional
    public void consumeStock(Long productId, BigDecimal quantity, BigDecimal preferredMrp) {
        if (productId == null || quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        BigDecimal remainingToDeduct = quantity;
        BigDecimal normalizedPreferred = normalizeMrp(preferredMrp);

        if (normalizedPreferred != null && normalizedPreferred.compareTo(BigDecimal.ZERO) > 0) {
            remainingToDeduct = deductBatches(
                    repository.lockActiveBatchesForMrp(productId, normalizedPreferred),
                    remainingToDeduct
            );
        }

        if (remainingToDeduct.compareTo(BigDecimal.ZERO) > 0) {
            deductBatches(repository.lockActiveBatchesFifo(productId), remainingToDeduct);
        }
    }

    @Transactional
    public void restoreStock(Long productId, BigDecimal quantity, BigDecimal rawMrp, String sourceLabel) {
        if (productId == null || quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        BigDecimal mrp = normalizeMrp(rawMrp);
        if (mrp == null || mrp.compareTo(BigDecimal.ZERO) <= 0) {
            mrp = findLatestKnownMrp(productId);
        }
        if (mrp == null || mrp.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        String label = sourceLabel != null && !sourceLabel.isBlank() ? sourceLabel : "Stock Adjustment";
        repository.upsertRestoreBatch(productId, mrp, label, quantity);
    }

    @Transactional
    public void adjustStock(Long productId, BigDecimal delta, String sourceLabel) {
        if (productId == null || delta == null || delta.compareTo(BigDecimal.ZERO) == 0) {
            return;
        }
        if (delta.compareTo(BigDecimal.ZERO) > 0) {
            restoreStock(productId, delta, null, sourceLabel);
        } else {
            consumeStock(productId, delta.abs(), null);
        }
    }

    public List<ActiveMrpView> findActiveMrps(Long productId) {
        return repository.findActiveMrps(productId);
    }

    public ProductMrpBatchesResponse getProductBatches(UUID productUuid) {
        if (inventoryRepository == null) {
            throw new IllegalStateException("InventoryRepository is required.");
        }
        InventoryStock stock = inventoryRepository.findStockByUuid(productUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND));
        List<MrpBatchResponse> batches = repository.findByProductUuid(productUuid);
        BigDecimal totalBatchRemaining = batches.stream()
                .map(MrpBatchResponse::qtyRemaining)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ProductMrpBatchesResponse(toStockResponse(stock), batches, totalBatchRemaining);
    }

    @Transactional
    public BatchStockOperationResponse adjustBatchStock(UUID batchUuid, BatchStockAdjustmentRequest req) {
        if (inventoryRepository == null) {
            throw new IllegalStateException("InventoryRepository is required.");
        }
        if (batchUuid == null || req == null) {
            throw new ApiException(InventoryErrorCode.INVALID_STOCK_ADJUSTMENT);
        }
        String type = req.adjustmentType() == null ? "" : req.adjustmentType().trim().toUpperCase(Locale.ROOT);
        if (!"INCREASE".equals(type) && !"DECREASE".equals(type)) {
            throw new ApiException(InventoryErrorCode.INVALID_STOCK_ADJUSTMENT);
        }
        BigDecimal quantity = req.quantity();
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(InventoryErrorCode.INVALID_STOCK_QUANTITY);
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw new ApiException(InventoryErrorCode.INVALID_STOCK_ADJUSTMENT);
        }

        // Consistent lock order: products -> inventory_mrp_batches
        Long productId = repository.findProductIdByBatchUuid(batchUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.MRP_BATCH_NOT_FOUND));
        InventoryStock productStock = inventoryRepository.findStockByIdForUpdate(productId)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND));
        LockedBatch batch = repository.lockBatchByUuidForUpdate(batchUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.MRP_BATCH_NOT_FOUND));

        if (req.productUuid() != null && !req.productUuid().equals(batch.productUuid())) {
            throw new ApiException(InventoryErrorCode.MRP_BATCH_PRODUCT_MISMATCH);
        }
        if ("INACTIVE".equalsIgnoreCase(batch.status())) {
            throw new ApiException(InventoryErrorCode.MRP_BATCH_INACTIVE);
        }

        BigDecimal normalizedQty = quantity.setScale(3, RoundingMode.HALF_UP);
        BigDecimal delta = "DECREASE".equals(type) ? normalizedQty.negate() : normalizedQty;
        BigDecimal batchBefore = batch.qtyRemaining();
        BigDecimal batchAfter = batchBefore.add(delta);
        if (batchAfter.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(InventoryErrorCode.MRP_BATCH_INSUFFICIENT_STOCK);
        }

        BigDecimal productBefore = productStock.quantity();
        BigDecimal productAfter = productBefore.add(delta);
        if (productAfter.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(InventoryErrorCode.INSUFFICIENT_STOCK);
        }

        String reason = req.reason().trim();
        String notes = req.notes() != null && !req.notes().isBlank() ? req.notes().trim() : null;

        repository.updateBatchRemainingQtyByUuid(batchUuid, batchAfter);
        inventoryRepository.updateProductQuantity(productId, productAfter);

        UUID adjustmentUuid = UUID.randomUUID();
        Long adjustmentId = inventoryRepository.createAdjustment(
                adjustmentUuid,
                reason,
                notes
        );
        String movementNotes = formatBatchMovementNote(batch.mrp(), batchUuid, reason, notes);
        inventoryRepository.createMovement(
                UUID.randomUUID(),
                productId,
                InventoryMovementType.ADJUSTMENT,
                InventoryReferenceType.ADJUSTMENT,
                adjustmentId,
                delta,
                productBefore,
                productAfter,
                movementNotes
        );

        Map<String, Object> oldValues = new LinkedHashMap<>();
        oldValues.put("productUuid", batch.productUuid().toString());
        oldValues.put("batchUuid", batchUuid.toString());
        oldValues.put("mrp", batch.mrp());
        oldValues.put("batchQtyRemaining", batchBefore);
        oldValues.put("productQty", productBefore);

        Map<String, Object> newValues = new LinkedHashMap<>();
        newValues.put("adjustmentUuid", adjustmentUuid.toString());
        newValues.put("adjustmentType", type);
        newValues.put("quantityChange", delta);
        newValues.put("batchQtyRemaining", batchAfter);
        newValues.put("productQty", productAfter);
        newValues.put("reason", reason);
        if (notes != null) newValues.put("notes", notes);

        auditLogService.log(
                "ADJUST",
                "INVENTORY_MRP_BATCH",
                batchUuid.toString(),
                "MRP-wise stock adjustment (" + type + ") for MRP ₹" + batch.mrp().toPlainString(),
                oldValues,
                newValues
        );

        MrpBatchResponse updatedBatch = repository.findByUuid(batchUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.MRP_BATCH_NOT_FOUND));
        InventoryStock updatedStock = inventoryRepository.findStockById(productId).orElse(withQuantity(productStock, productAfter));
        return new BatchStockOperationResponse(
                updatedBatch,
                toStockResponse(updatedStock),
                delta,
                batchBefore,
                batchAfter,
                productBefore,
                productAfter
        );
    }

    @Transactional
    public BatchStockOperationResponse reconcileBatchStock(UUID batchUuid, BatchStockReconciliationRequest req) {
        if (inventoryRepository == null) {
            throw new IllegalStateException("InventoryRepository is required.");
        }
        if (batchUuid == null || req == null || req.physicalQuantity() == null
                || req.physicalQuantity().compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(InventoryErrorCode.INVALID_STOCK_QUANTITY);
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw new ApiException(InventoryErrorCode.INVALID_STOCK_ADJUSTMENT);
        }

        Long productId = repository.findProductIdByBatchUuid(batchUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.MRP_BATCH_NOT_FOUND));
        InventoryStock productStock = inventoryRepository.findStockByIdForUpdate(productId)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND));
        LockedBatch batch = repository.lockBatchByUuidForUpdate(batchUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.MRP_BATCH_NOT_FOUND));

        if (req.productUuid() != null && !req.productUuid().equals(batch.productUuid())) {
            throw new ApiException(InventoryErrorCode.MRP_BATCH_PRODUCT_MISMATCH);
        }
        if ("INACTIVE".equalsIgnoreCase(batch.status())) {
            throw new ApiException(InventoryErrorCode.MRP_BATCH_INACTIVE);
        }

        BigDecimal batchBefore = batch.qtyRemaining();
        BigDecimal batchAfter = req.physicalQuantity().setScale(3, RoundingMode.HALF_UP);
        BigDecimal delta = batchAfter.subtract(batchBefore);
        BigDecimal productBefore = productStock.quantity();
        BigDecimal productAfter = productBefore.add(delta);

        if (delta.compareTo(BigDecimal.ZERO) == 0) {
            MrpBatchResponse currentBatch = repository.findByUuid(batchUuid)
                    .orElseThrow(() -> new ApiException(InventoryErrorCode.MRP_BATCH_NOT_FOUND));
            InventoryStock currentStock = inventoryRepository.findStockById(productId).orElse(productStock);
            return new BatchStockOperationResponse(
                    currentBatch,
                    toStockResponse(currentStock),
                    BigDecimal.ZERO,
                    batchBefore,
                    batchAfter,
                    productBefore,
                    productBefore
            );
        }

        if (productAfter.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(InventoryErrorCode.INSUFFICIENT_STOCK);
        }

        String reason = req.reason().trim();
        String notes = req.notes() != null && !req.notes().isBlank() ? req.notes().trim() : null;

        repository.updateBatchRemainingQtyByUuid(batchUuid, batchAfter);
        inventoryRepository.updateProductQuantity(productId, productAfter);

        UUID adjustmentUuid = UUID.randomUUID();
        Long adjustmentId = inventoryRepository.createAdjustment(
                adjustmentUuid,
                "RECONCILIATION: " + reason,
                notes
        );
        String movementNotes = formatBatchMovementNote(
                batch.mrp(),
                batchUuid,
                "Reconciliation (" + reason + "): batch " + batchBefore.stripTrailingZeros().toPlainString()
                        + " -> " + batchAfter.stripTrailingZeros().toPlainString(),
                notes
        );
        inventoryRepository.createMovement(
                UUID.randomUUID(),
                productId,
                InventoryMovementType.RECONCILIATION,
                InventoryReferenceType.RECONCILIATION,
                adjustmentId,
                delta,
                productBefore,
                productAfter,
                movementNotes
        );

        Map<String, Object> oldValues = new LinkedHashMap<>();
        oldValues.put("productUuid", batch.productUuid().toString());
        oldValues.put("batchUuid", batchUuid.toString());
        oldValues.put("mrp", batch.mrp());
        oldValues.put("batchQtyRemaining", batchBefore);
        oldValues.put("productQty", productBefore);

        Map<String, Object> newValues = new LinkedHashMap<>();
        newValues.put("reconciliationUuid", adjustmentUuid.toString());
        newValues.put("physicalCount", batchAfter);
        newValues.put("delta", delta);
        newValues.put("batchQtyRemaining", batchAfter);
        newValues.put("productQty", productAfter);
        newValues.put("reason", reason);
        if (notes != null) newValues.put("notes", notes);

        auditLogService.log(
                "RECONCILE",
                "INVENTORY_MRP_BATCH",
                batchUuid.toString(),
                "MRP-wise stock reconciliation for MRP ₹" + batch.mrp().toPlainString(),
                oldValues,
                newValues
        );

        MrpBatchResponse updatedBatch = repository.findByUuid(batchUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.MRP_BATCH_NOT_FOUND));
        InventoryStock updatedStock = inventoryRepository.findStockById(productId).orElse(withQuantity(productStock, productAfter));
        return new BatchStockOperationResponse(
                updatedBatch,
                toStockResponse(updatedStock),
                delta,
                batchBefore,
                batchAfter,
                productBefore,
                productAfter
        );
    }

    @Transactional
    public ProductMrpBatchesResponse reconcileProductBatches(UUID productUuid, ProductBatchReconciliationRequest req) {
        if (inventoryRepository == null) {
            throw new IllegalStateException("InventoryRepository is required.");
        }
        if (productUuid == null || req == null || req.items() == null || req.items().isEmpty()) {
            throw new ApiException(InventoryErrorCode.MRP_BATCH_REQUIRED);
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw new ApiException(InventoryErrorCode.INVALID_STOCK_ADJUSTMENT);
        }

        InventoryStock productStock = inventoryRepository.findStockByUuidForUpdate(productUuid)
                .orElseThrow(() -> new ApiException(InventoryErrorCode.INVENTORY_PRODUCT_NOT_FOUND));
        List<LockedBatch> allBatches = repository.lockProductBatchesForUpdate(productStock.productId());
        List<LockedBatch> reconcilableBatches = allBatches.stream()
                .filter(b -> !"INACTIVE".equalsIgnoreCase(b.status()))
                .toList();

        if (reconcilableBatches.isEmpty()) {
            throw new ApiException(InventoryErrorCode.MRP_BATCH_REQUIRED);
        }

        Map<UUID, BigDecimal> submittedByBatch = new HashMap<>();
        for (ProductBatchReconciliationRequest.BatchCountItem item : req.items()) {
            if (item.batchUuid() == null || item.physicalQuantity() == null
                    || item.physicalQuantity().compareTo(BigDecimal.ZERO) < 0) {
                throw new ApiException(InventoryErrorCode.INVALID_STOCK_QUANTITY);
            }
            if (submittedByBatch.put(item.batchUuid(), item.physicalQuantity().setScale(3, RoundingMode.HALF_UP)) != null) {
                throw new ApiException(InventoryErrorCode.INVALID_STOCK_ADJUSTMENT);
            }
        }

        Set<UUID> expectedUuids = new HashSet<>();
        for (LockedBatch b : reconcilableBatches) {
            expectedUuids.add(b.uuid());
        }
        if (!submittedByBatch.keySet().equals(expectedUuids)) {
            throw new ApiException(InventoryErrorCode.MRP_BATCH_REQUIRED);
        }

        BigDecimal totalDelta = BigDecimal.ZERO;
        List<Map<String, Object>> batchDiffs = new ArrayList<>();
        for (LockedBatch batch : reconcilableBatches) {
            BigDecimal nextQty = submittedByBatch.get(batch.uuid());
            BigDecimal delta = nextQty.subtract(batch.qtyRemaining());
            if (delta.compareTo(BigDecimal.ZERO) != 0) {
                repository.updateBatchRemainingQtyByUuid(batch.uuid(), nextQty);
                totalDelta = totalDelta.add(delta);
                Map<String, Object> diff = new LinkedHashMap<>();
                diff.put("batchUuid", batch.uuid().toString());
                diff.put("mrp", batch.mrp());
                diff.put("before", batch.qtyRemaining());
                diff.put("after", nextQty);
                diff.put("delta", delta);
                batchDiffs.add(diff);
            }
        }

        if (totalDelta.compareTo(BigDecimal.ZERO) != 0) {
            BigDecimal productBefore = productStock.quantity();
            BigDecimal productAfter = productBefore.add(totalDelta);
            if (productAfter.compareTo(BigDecimal.ZERO) < 0) {
                throw new ApiException(InventoryErrorCode.INSUFFICIENT_STOCK);
            }
            String reason = req.reason().trim();
            String notes = req.notes() != null && !req.notes().isBlank() ? req.notes().trim() : null;
            inventoryRepository.updateProductQuantity(productStock.productId(), productAfter);
            UUID adjustmentUuid = UUID.randomUUID();
            Long adjustmentId = inventoryRepository.createAdjustment(
                    adjustmentUuid,
                    "RECONCILIATION: " + reason,
                    notes
            );
            String movementNotes = "[Product-wide MRP Reconciliation | " + batchDiffs.size() + " batch(es)] "
                    + reason + (notes != null ? " — " + notes : "");
            if (movementNotes.length() > 500) {
                movementNotes = movementNotes.substring(0, 500);
            }
            inventoryRepository.createMovement(
                    UUID.randomUUID(),
                    productStock.productId(),
                    InventoryMovementType.RECONCILIATION,
                    InventoryReferenceType.RECONCILIATION,
                    adjustmentId,
                    totalDelta,
                    productBefore,
                    productAfter,
                    movementNotes
            );
            auditLogService.log(
                    "RECONCILE",
                    "INVENTORY_MRP_BATCH",
                    productUuid.toString(),
                    "Product-wide MRP-wise reconciliation (" + reason + ")",
                    Map.of("productQty", productBefore),
                    Map.of("productQty", productAfter, "totalDelta", totalDelta, "batches", batchDiffs)
            );
        }

        return getProductBatches(productUuid);
    }

    private static String formatBatchMovementNote(BigDecimal mrp, UUID batchUuid, String reason, String notes) {
        StringBuilder sb = new StringBuilder();
        sb.append("[MRP ₹").append(mrp.stripTrailingZeros().toPlainString())
                .append(" | Batch ").append(batchUuid).append("] ")
                .append(reason);
        if (notes != null && !notes.isBlank()) {
            sb.append(" — ").append(notes);
        }
        String result = sb.toString();
        return result.length() > 500 ? result.substring(0, 500) : result;
    }

    private static InventoryStock withQuantity(InventoryStock stock, BigDecimal qty) {
        return new InventoryStock(
                stock.productId(),
                stock.productUuid(),
                stock.productCode(),
                stock.partNo(),
                stock.productName(),
                qty,
                stock.minimumStock(),
                stock.unit(),
                stock.brandName(),
                stock.categoryName(),
                stock.activeMrpBatchCount()
        );
    }

    private static InventoryStockResponse toStockResponse(InventoryStock stock) {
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

    public PageResponse<MrpBatchResponse> listPaged(String status, String search, int page, int size) {
        return repository.listPaged(status, search, page, size);
    }

    public MrpBatchSummary getSummary() {
        return repository.getSummary();
    }

    @Transactional
    public MrpBatchResponse createManualBatch(
            UUID productUuid,
            BigDecimal mrp,
            BigDecimal purchaseRate,
            BigDecimal salesPercentage,
            BigDecimal qtyReceived,
            String supplierName,
            LocalDate purchaseDate
    ) {
        if (productUuid == null) {
            throw new IllegalArgumentException("Product is required.");
        }
        if (mrp == null || mrp.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("MRP must be greater than zero.");
        }
        if (purchaseRate == null || purchaseRate.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Purchase rate cannot be negative.");
        }
        if (qtyReceived == null || qtyReceived.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Received quantity must be greater than zero.");
        }
        if (salesPercentage != null
                && (salesPercentage.compareTo(BigDecimal.ZERO) < 0 || salesPercentage.compareTo(new BigDecimal("100")) > 0)) {
            throw new IllegalArgumentException("Sales discount percentage must be between 0 and 100.");
        }

        Long productId = repository.findProductIdByUuid(productUuid)
                .orElseThrow(() -> new IllegalArgumentException("Product not found."));

        BigDecimal normalizedMrp = mrp.setScale(2, RoundingMode.HALF_UP);
        BigDecimal normalizedPurchaseRate = purchaseRate.setScale(2, RoundingMode.HALF_UP);
        BigDecimal normalizedSalesPct = salesPercentage != null
                ? salesPercentage.setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal normalizedQty = qtyReceived.setScale(3, RoundingMode.HALF_UP);
        String resolvedSupplier = supplierName != null && !supplierName.isBlank()
                ? supplierName.trim()
                : "Manual Entry";
        LocalDate resolvedDate = purchaseDate != null ? purchaseDate : LocalDate.now();

        boolean existedBefore = repository.findByProductIdAndMrp(productId, normalizedMrp).isPresent();

        repository.upsertReceiptBatch(
                productId,
                normalizedMrp,
                normalizedPurchaseRate,
                normalizedSalesPct,
                resolvedSupplier,
                resolvedDate,
                null,
                normalizedQty
        );

        repository.addProductStockAndRecordMovement(
                productId,
                normalizedQty,
                "Added via MRP Batches (MRP ₹" + normalizedMrp.toPlainString() + ", Supplier: " + resolvedSupplier + ")"
        );

        MrpBatchResponse saved = repository.findByProductIdAndMrp(productId, normalizedMrp)
                .orElseThrow(() -> new IllegalArgumentException("Created MRP batch could not be loaded."));

        java.util.Map<String, Object> newValues = new java.util.LinkedHashMap<>();
        newValues.put("productUuid", productUuid.toString());
        newValues.put("mrp", normalizedMrp);
        newValues.put("purchaseRate", normalizedPurchaseRate);
        newValues.put("salesPercentage", normalizedSalesPct);
        newValues.put("qtyAdded", normalizedQty);
        newValues.put("qtyRemaining", saved.qtyRemaining());
        newValues.put("supplierName", resolvedSupplier);
        newValues.put("purchaseDate", resolvedDate.toString());

        auditLogService.log(
                existedBefore ? "UPDATE" : "CREATE",
                "INVENTORY_MRP_BATCH",
                saved.uuid().toString(),
                (existedBefore ? "Merged stock into existing" : "Created") + " inventory MRP batch for " + saved.productName(),
                null,
                newValues
        );

        return saved;
    }

    @Transactional
    public MrpBatchResponse updateBatchDetails(
            UUID uuid,
            BigDecimal purchaseRate,
            BigDecimal mrp,
            BigDecimal qtyReceived
    ) {
        if (uuid == null) {
            throw new IllegalArgumentException("MRP batch identifier is required.");
        }
        if (purchaseRate == null || purchaseRate.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Purchase rate cannot be negative.");
        }
        if (mrp == null || mrp.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("MRP must be greater than zero.");
        }
        if (qtyReceived == null || qtyReceived.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Received quantity cannot be negative.");
        }

        MrpBatchRepository.EditableBatch existing = repository.lockEditableBatch(uuid)
                .orElseThrow(() -> new IllegalArgumentException("MRP batch not found."));

        BigDecimal normalizedMrp = mrp.setScale(2, RoundingMode.HALF_UP);
        BigDecimal normalizedPurchaseRate = purchaseRate.setScale(2, RoundingMode.HALF_UP);
        BigDecimal normalizedReceived = qtyReceived.setScale(3, RoundingMode.HALF_UP);

        BigDecimal consumedQty = existing.qtyReceived().subtract(existing.qtyRemaining())
                .max(BigDecimal.ZERO);
        if (normalizedReceived.compareTo(consumedQty) < 0) {
            throw new IllegalArgumentException(
                    "Received quantity cannot be less than already consumed quantity (" +
                            consumedQty.stripTrailingZeros().toPlainString() + ")."
            );
        }

        if (repository.existsOtherBatchWithMrp(existing.productId(), normalizedMrp, uuid)) {
            throw new IllegalArgumentException(
                    "Another MRP batch already exists for this product and MRP. Merge or reconcile the batches before changing the MRP."
            );
        }

        BigDecimal qtyDelta = normalizedReceived.subtract(existing.qtyReceived());
        BigDecimal nextRemaining = existing.qtyRemaining().add(qtyDelta);
        if (nextRemaining.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("The update would result in negative remaining stock.");
        }

        repository.updateBatchDetails(uuid, normalizedPurchaseRate, normalizedMrp, normalizedReceived, nextRemaining);
        if (qtyDelta.compareTo(BigDecimal.ZERO) != 0) {
            repository.addProductStockAndRecordMovement(
                    existing.productId(),
                    qtyDelta,
                    "Updated received qty via MRP Batches (MRP ₹" + normalizedMrp.toPlainString() + ")"
            );
        }

        java.util.Map<String, Object> oldValues = new java.util.LinkedHashMap<>();
        oldValues.put("purchaseRate", existing.purchaseRate());
        oldValues.put("mrp", existing.mrp());
        oldValues.put("qtyReceived", existing.qtyReceived());
        oldValues.put("qtyRemaining", existing.qtyRemaining());

        java.util.Map<String, Object> newValues = new java.util.LinkedHashMap<>();
        newValues.put("purchaseRate", normalizedPurchaseRate);
        newValues.put("mrp", normalizedMrp);
        newValues.put("qtyReceived", normalizedReceived);
        newValues.put("qtyRemaining", nextRemaining);

        auditLogService.log(
                "UPDATE",
                "INVENTORY_MRP_BATCH",
                uuid.toString(),
                "Updated purchase rate, MRP and received quantity for an inventory MRP batch.",
                oldValues,
                newValues
        );

        return repository.findByUuid(uuid)
                .orElseThrow(() -> new IllegalArgumentException("Updated MRP batch could not be loaded."));
    }

    @Transactional
    public MrpBatchResponse updateStatus(UUID uuid, String rawStatus) {
        MrpBatchResponse existing = repository.findByUuid(uuid)
                .orElseThrow(() -> new IllegalArgumentException("MRP batch not found."));
        String normalized = rawStatus == null ? "" : rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw new IllegalArgumentException("Status must be ACTIVE or INACTIVE.");
        }
        if ("ACTIVE".equals(normalized)
                && (existing.qtyRemaining() == null || existing.qtyRemaining().compareTo(BigDecimal.ZERO) <= 0)) {
            throw new IllegalArgumentException("Cannot activate an exhausted MRP batch with 0 remaining quantity.");
        }
        repository.updateStatus(uuid, normalized);
        return repository.findByUuid(uuid).orElseThrow();
    }

    private BigDecimal deductBatches(List<ActiveBatchRow> batches, BigDecimal remainingToDeduct) {
        BigDecimal remaining = remainingToDeduct;
        for (ActiveBatchRow batch : batches) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal take = batch.qtyRemaining().min(remaining);
            BigDecimal nextQty = batch.qtyRemaining().subtract(take);
            repository.updateBatchRemainingQty(batch.id(), nextQty);
            remaining = remaining.subtract(take);
        }
        return remaining;
    }

    private BigDecimal resolveEffectiveMrp(
            Long productId,
            BigDecimal rawMrp,
            BigDecimal purchasePrice,
            BigDecimal purchasePercentage
    ) {
        if (rawMrp != null && rawMrp.compareTo(BigDecimal.ZERO) > 0) {
            return normalizeMrp(rawMrp);
        }
        if (purchasePrice != null && purchasePrice.compareTo(BigDecimal.ZERO) > 0
                && purchasePercentage != null && purchasePercentage.compareTo(BigDecimal.ZERO) > 0
                && purchasePercentage.compareTo(new BigDecimal("100")) < 0) {
            BigDecimal divisor = BigDecimal.ONE.subtract(
                    purchasePercentage.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP)
            );
            return purchasePrice.divide(divisor, 2, RoundingMode.HALF_UP);
        }
        return repository.findProductSellingPrice(productId).map(MrpBatchService::normalizeMrp).orElse(null);
    }

    private BigDecimal findLatestKnownMrp(Long productId) {
        return repository.findLatestKnownMrp(productId)
                .map(MrpBatchService::normalizeMrp)
                .orElseGet(() -> repository.findProductSellingPrice(productId)
                        .map(MrpBatchService::normalizeMrp)
                        .orElse(null));
    }

    private static BigDecimal normalizeMrp(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }
}
