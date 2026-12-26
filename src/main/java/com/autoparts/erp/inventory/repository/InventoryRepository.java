package com.autoparts.erp.inventory.repository;

import com.autoparts.erp.inventory.enums.InventoryMovementType;
import com.autoparts.erp.inventory.enums.InventoryReferenceType;
import com.autoparts.erp.inventory.model.InventoryMovement;
import com.autoparts.erp.inventory.model.InventoryStock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.autoparts.erp.inventory.dto.VelocityThresholdSettings;

import com.autoparts.erp.inventory.dto.InventorySummaryResponse;
import com.autoparts.erp.inventory.dto.StockVelocityResponse;
import com.autoparts.erp.inventory.dto.VelocityThresholdUpdateRequest;
import java.time.OffsetDateTime;
public interface InventoryRepository {

    VelocityThresholdSettings getVelocityThresholdSettings();
    VelocityThresholdSettings updateVelocityThresholdSettings(VelocityThresholdUpdateRequest request);


    Optional<InventoryStock> findStockByUuid(UUID productUuid);

    Optional<InventoryStock> findStockById(Long productId);

    Optional<InventoryStock> findStockByUuidForUpdate(UUID productUuid);

    Optional<InventoryStock> findStockByIdForUpdate(Long productId);

    List<InventoryStock> findAllStock();

    List<InventoryStock> findStockPaged(
        int offset,
        int limit,
        String search,
        String sortBy,
        String sortDir
    );

    long countStockPaged(String search);

    List<InventoryStock> findLowStock();

    List<InventoryStock> findLowStockPaged(
        int offset,
        int limit,
        String search,
        String sortBy,
        String sortDir
    );

    long countLowStockPaged(String search);

    Long createAdjustment(
            UUID uuid,
            String reason,
            String notes
    );

    void updateProductQuantity(
            Long productId,
            BigDecimal quantity
    );

    void createMovement(
            UUID uuid,
            Long productId,
            InventoryMovementType movementType,
            InventoryReferenceType referenceType,
            Long referenceId,
            BigDecimal quantityChange,
            BigDecimal quantityBefore,
            BigDecimal quantityAfter,
            String notes
    );

    List<InventoryMovement> findMovements(
            UUID productUuid,
            InventoryMovementType movementType,
            LocalDate fromDate,
            LocalDate toDate,
            String search,
            int limit,
            int offset
    );

    long countMovements(
            UUID productUuid,
            InventoryMovementType movementType,
            LocalDate fromDate,
            LocalDate toDate,
            String search
    );

    InventorySummaryResponse getInventorySummary();

    List<InventoryStock> findStockPaged(
        int offset,
        int limit,
        String search,
        String stockStatus,
        String sortBy,
        String sortDir
    );

    long countStockPaged(String search, String stockStatus);



    Optional<InventoryMovement> findMovementByUuid(UUID movementUuid);

    void addQuarantineOrScrapQuantity(Long productId, BigDecimal quantity, boolean scrap);

    default StockVelocityResponse getStockVelocity(
            LocalDate fromDate,
            LocalDate toDate,
            OffsetDateTime fromTimestamp,
            OffsetDateTime toTimestamp,
            LocalDate prevFromDate,
            LocalDate prevToDate,
            OffsetDateTime prevFromTimestamp,
            OffsetDateTime prevToTimestamp,
            long periodDays,
            String businessTimeZone,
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
        return null;
    }

    default Optional<StockVelocityResponse.ProductVelocityDetailResponse> getProductVelocityDetail(
            UUID productUuid,
            LocalDate fromDate,
            LocalDate toDate,
            OffsetDateTime fromTimestamp,
            OffsetDateTime toTimestamp,
            LocalDate prevFromDate,
            LocalDate prevToDate,
            OffsetDateTime prevFromTimestamp,
            OffsetDateTime prevToTimestamp,
            long periodDays,
            String businessTimeZone
    ) {
        return Optional.empty();
    }

    default Optional<StockVelocityResponse.ProductProcurementResponse> getProductProcurementIntelligence(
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
        return Optional.empty();
    }

    default StockVelocityResponse.SupplierProductMatrixResponse getSupplierProductMatrix(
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
        return null;
    }
}