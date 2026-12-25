package com.autoparts.erp.inventory.repository;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.inventory.service.MrpBatchService.ActiveMrpView;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchResponse;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchSummary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MrpBatchRepository {

    record ActiveBatchRow(long id, BigDecimal qtyRemaining) {}

    record EditableBatch(
            long id,
            Long productId,
            BigDecimal purchaseRate,
            BigDecimal mrp,
            BigDecimal qtyReceived,
            BigDecimal qtyRemaining
    ) {}

    record LockedBatch(
            long id,
            UUID uuid,
            Long productId,
            UUID productUuid,
            BigDecimal purchaseRate,
            BigDecimal mrp,
            BigDecimal qtyReceived,
            BigDecimal qtyRemaining,
            String status
    ) {}

    Optional<Long> findProductIdByBatchUuid(UUID batchUuid);

    Optional<LockedBatch> lockBatchByUuidForUpdate(UUID batchUuid);

    List<LockedBatch> lockProductBatchesForUpdate(Long productId);

    List<MrpBatchResponse> findByProductUuid(UUID productUuid);

    int updateBatchRemainingQtyByUuid(UUID uuid, BigDecimal nextQty);

    Optional<String> findPurchaseSupplierName(Long purchaseId);

    Optional<BigDecimal> findPurchaseProductResolvedMrp(Long purchaseProductId);

    Optional<BigDecimal> findLatestKnownMrp(Long productId);

    Optional<BigDecimal> findProductSellingPrice(Long productId);

    Optional<Long> findProductIdByUuid(UUID productUuid);

    Optional<MrpBatchResponse> findByProductIdAndMrp(Long productId, BigDecimal mrp);

    void addProductStockAndRecordMovement(Long productId, BigDecimal qtyDelta, String notes);

    void upsertReceiptBatch(
            Long productId,
            BigDecimal mrp,
            BigDecimal purchasePrice,
            BigDecimal salesPercentage,
            String supplierName,
            LocalDate purchaseDate,
            Long purchaseId,
            BigDecimal qty
    );

    List<ActiveBatchRow> lockActiveBatchesForMrp(Long productId, BigDecimal mrp);

    List<ActiveBatchRow> lockActiveBatchesFifo(Long productId);

    void updateBatchRemainingQty(long batchId, BigDecimal nextQty);

    void upsertRestoreBatch(Long productId, BigDecimal mrp, String sourceLabel, BigDecimal qty);

    List<ActiveMrpView> findActiveMrps(Long productId);

    PageResponse<MrpBatchResponse> listPaged(String status, String search, int page, int size);

    MrpBatchSummary getSummary();

    Optional<MrpBatchResponse> findByUuid(UUID uuid);

    Optional<EditableBatch> lockEditableBatch(UUID uuid);

    boolean existsOtherBatchWithMrp(Long productId, BigDecimal mrp, UUID excludedUuid);

    int updateBatchDetails(UUID uuid, BigDecimal purchaseRate, BigDecimal mrp,
                           BigDecimal qtyReceived, BigDecimal qtyRemaining);

    int updateStatus(UUID uuid, String status);
}
