package com.autoparts.erp.inventory.service;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.inventory.dto.InventoryMovementResponse;
import com.autoparts.erp.inventory.dto.InventoryPageResponse;
import com.autoparts.erp.inventory.dto.InventoryStockResponse;
import com.autoparts.erp.inventory.dto.StockAdjustmentRequest;
import com.autoparts.erp.inventory.enums.InventoryMovementType;
import com.autoparts.erp.inventory.model.InventoryStock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface InventoryService {

    InventoryStock increaseStock(
            Long productId,
            BigDecimal quantity,
            Long purchaseId
    );

    InventoryStock decreaseStock(
            Long productId,
            BigDecimal quantity,
            Long saleId
    );

    InventoryStock initializeOpeningStock(
            Long productId,
            BigDecimal quantity
    );

    InventoryStock getCurrentStock(Long productId);

    InventoryStockResponse findStockByProductUuid(UUID productUuid);

    List<InventoryStockResponse> findAllStock();

    PageResponse<InventoryStockResponse> findStockPaged(
            int page,
            int size,
            String search,
            String sortBy,
            String sortDir
    );

    List<InventoryStockResponse> findLowStock();

    PageResponse<InventoryStockResponse> findLowStockPaged(
            int page,
            int size,
            String search,
            String sortBy,
            String sortDir
    );

    InventoryPageResponse<InventoryMovementResponse> findMovements(
            UUID productUuid,
            InventoryMovementType movementType,
            LocalDate fromDate,
            LocalDate toDate,
            String search,
            int page,
            int size
    );

    InventoryStockResponse adjustStock(
            UUID productUuid,
            StockAdjustmentRequest request
    );
    
    InventoryStock restoreStockFromSalesReturn(
    	    Long productId,
    	    BigDecimal quantity,
    	    Long salesReturnId
    	);

    InventoryStock restoreStockFromSalesCancellation(
            Long productId,
            BigDecimal quantity,
            Long cancellationId,
            String invoiceNumber
    );

    com.autoparts.erp.inventory.dto.InventorySummaryResponse getInventorySummary();

    PageResponse<InventoryStockResponse> findStockPaged(
            int page,
            int size,
            String search,
            String stockStatus,
            String sortBy,
            String sortDir
    );


    InventoryMovementResponse findMovementByUuid(UUID movementUuid);

    InventoryStockResponse reconcileStock(
            UUID productUuid,
            com.autoparts.erp.inventory.dto.StockReconciliationRequest request
    );

    void recordQuarantineOrScrapReturn(
            Long productId,
            BigDecimal quantity,
            boolean scrap,
            Long salesReturnId
    );

    default com.autoparts.erp.inventory.dto.StockVelocityResponse getStockVelocity(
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
        return null;
    }

    default com.autoparts.erp.inventory.dto.StockVelocityResponse.ProductVelocityDetailResponse getProductVelocityDetail(
            UUID productUuid,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        return null;
    }

    default com.autoparts.erp.inventory.dto.StockVelocityResponse.ProductProcurementResponse getProductProcurementIntelligence(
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
        return null;
    }

    default com.autoparts.erp.inventory.dto.StockVelocityResponse.SupplierProductMatrixResponse getSupplierProductMatrix(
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