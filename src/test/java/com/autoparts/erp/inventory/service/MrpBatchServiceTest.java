package com.autoparts.erp.inventory.service;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.common.exception.ApiException;
import com.autoparts.erp.inventory.dto.BatchStockAdjustmentRequest;
import com.autoparts.erp.inventory.dto.BatchStockOperationResponse;
import com.autoparts.erp.inventory.dto.BatchStockReconciliationRequest;
import com.autoparts.erp.inventory.dto.ProductBatchReconciliationRequest;
import com.autoparts.erp.inventory.dto.ProductBatchReconciliationRequest.BatchCountItem;
import com.autoparts.erp.inventory.dto.ProductMrpBatchesResponse;
import com.autoparts.erp.inventory.enums.InventoryMovementType;
import com.autoparts.erp.inventory.enums.InventoryReferenceType;
import com.autoparts.erp.inventory.exception.InventoryErrorCode;
import com.autoparts.erp.inventory.model.InventoryStock;
import com.autoparts.erp.inventory.repository.InventoryRepository;
import com.autoparts.erp.inventory.repository.MrpBatchRepository;
import com.autoparts.erp.inventory.repository.MrpBatchRepository.EditableBatch;
import com.autoparts.erp.inventory.repository.MrpBatchRepository.LockedBatch;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MrpBatchServiceTest {

    @Mock
    private MrpBatchRepository repository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private InventoryRepository inventoryRepository;

    private MrpBatchService service;

    @BeforeEach
    void setUp() {
        service = new MrpBatchService(repository, auditLogService, inventoryRepository);
    }

    @Test
    void updateBatchDetails_syncsProductStockWhenReceivedQtyIncreases() {
        UUID batchUuid = UUID.randomUUID();
        UUID productUuid = UUID.randomUUID();
        EditableBatch existing = new EditableBatch(
                10L, 42L,
                new BigDecimal("100.00"),
                new BigDecimal("150.00"),
                new BigDecimal("10.000"),
                new BigDecimal("6.000")
        );
        MrpBatchResponse updatedResponse = batchResponse(
                batchUuid, productUuid, "150.00", "15.000", "11.000", "ACTIVE"
        );

        when(repository.lockEditableBatch(batchUuid)).thenReturn(Optional.of(existing));
        when(repository.existsOtherBatchWithMrp(42L, new BigDecimal("150.00"), batchUuid)).thenReturn(false);
        when(repository.findByUuid(batchUuid)).thenReturn(Optional.of(updatedResponse));

        MrpBatchResponse result = service.updateBatchDetails(
                batchUuid,
                new BigDecimal("100.00"),
                new BigDecimal("150.00"),
                new BigDecimal("15.000")
        );

        assertEquals(new BigDecimal("11.000"), result.qtyRemaining());
        verify(repository).updateBatchDetails(
                batchUuid,
                new BigDecimal("100.00"),
                new BigDecimal("150.00"),
                new BigDecimal("15.000"),
                new BigDecimal("11.000")
        );
        verify(repository).addProductStockAndRecordMovement(
                eq(42L),
                eq(new BigDecimal("5.000")),
                anyString()
        );
    }

    @Test
    void updateBatchDetails_syncsProductStockWhenReceivedQtyDecreases() {
        UUID batchUuid = UUID.randomUUID();
        UUID productUuid = UUID.randomUUID();
        EditableBatch existing = new EditableBatch(
                10L, 42L,
                new BigDecimal("100.00"),
                new BigDecimal("150.00"),
                new BigDecimal("10.000"),
                new BigDecimal("6.000")
        );
        MrpBatchResponse updatedResponse = batchResponse(
                batchUuid, productUuid, "150.00", "7.000", "3.000", "ACTIVE"
        );

        when(repository.lockEditableBatch(batchUuid)).thenReturn(Optional.of(existing));
        when(repository.existsOtherBatchWithMrp(42L, new BigDecimal("150.00"), batchUuid)).thenReturn(false);
        when(repository.findByUuid(batchUuid)).thenReturn(Optional.of(updatedResponse));

        service.updateBatchDetails(
                batchUuid,
                new BigDecimal("100.00"),
                new BigDecimal("150.00"),
                new BigDecimal("7.000")
        );

        verify(repository).addProductStockAndRecordMovement(
                eq(42L),
                eq(new BigDecimal("-3.000")),
                anyString()
        );
    }

    @Test
    void updateBatchDetails_doesNotAdjustProductStockWhenReceivedQtyUnchanged() {
        UUID batchUuid = UUID.randomUUID();
        UUID productUuid = UUID.randomUUID();
        EditableBatch existing = new EditableBatch(
                10L, 42L,
                new BigDecimal("100.00"),
                new BigDecimal("150.00"),
                new BigDecimal("10.000"),
                new BigDecimal("6.000")
        );
        MrpBatchResponse updatedResponse = batchResponse(
                batchUuid, productUuid, "160.00", "10.000", "6.000", "ACTIVE"
        );

        when(repository.lockEditableBatch(batchUuid)).thenReturn(Optional.of(existing));
        when(repository.existsOtherBatchWithMrp(42L, new BigDecimal("160.00"), batchUuid)).thenReturn(false);
        when(repository.findByUuid(batchUuid)).thenReturn(Optional.of(updatedResponse));

        service.updateBatchDetails(
                batchUuid,
                new BigDecimal("105.00"),
                new BigDecimal("160.00"),
                new BigDecimal("10.000")
        );

        verify(repository, never()).addProductStockAndRecordMovement(
                eq(42L),
                any(),
                anyString()
        );
    }

    @Test
    void adjustBatchStock_decreasesSelectedBatchAndUpdatesProductAndMovement() {
        UUID batchUuid = UUID.randomUUID();
        UUID productUuid = UUID.randomUUID();
        LockedBatch lockedBatch = new LockedBatch(
                10L, batchUuid, 42L, productUuid,
                new BigDecimal("350.00"), new BigDecimal("480.00"),
                new BigDecimal("40.000"), new BigDecimal("40.000"), "ACTIVE"
        );
        InventoryStock productBefore = new InventoryStock(
                42L, productUuid, "BP-1", "PART-1", "Brake Pad A",
                new BigDecimal("80.000"), new BigDecimal("5.000"), "PCS"
        );
        InventoryStock productAfter = new InventoryStock(
                42L, productUuid, "BP-1", "PART-1", "Brake Pad A",
                new BigDecimal("70.000"), new BigDecimal("5.000"), "PCS"
        );

        when(repository.findProductIdByBatchUuid(batchUuid)).thenReturn(Optional.of(42L));
        when(inventoryRepository.findStockByIdForUpdate(42L)).thenReturn(Optional.of(productBefore));
        when(repository.lockBatchByUuidForUpdate(batchUuid)).thenReturn(Optional.of(lockedBatch));
        when(inventoryRepository.createAdjustment(any(), eq("Damaged"), eq("Box torn"))).thenReturn(99L);
        when(repository.findByUuid(batchUuid)).thenReturn(Optional.of(
                batchResponse(batchUuid, productUuid, "480.00", "40.000", "30.000", "ACTIVE")
        ));
        when(inventoryRepository.findStockById(42L)).thenReturn(Optional.of(productAfter));

        BatchStockOperationResponse res = service.adjustBatchStock(
                batchUuid,
                new BatchStockAdjustmentRequest("DECREASE", new BigDecimal("10.000"), "Damaged", "Box torn", productUuid)
        );

        assertEquals(new BigDecimal("-10.000"), res.quantityChange());
        assertEquals(new BigDecimal("30.000"), res.batchQtyAfter());
        assertEquals(new BigDecimal("70.000"), res.productQtyAfter());
        verify(repository).updateBatchRemainingQtyByUuid(batchUuid, new BigDecimal("30.000"));
        verify(inventoryRepository).updateProductQuantity(42L, new BigDecimal("70.000"));
        verify(inventoryRepository).createMovement(
                any(UUID.class), eq(42L),
                eq(InventoryMovementType.ADJUSTMENT), eq(InventoryReferenceType.ADJUSTMENT),
                eq(99L), eq(new BigDecimal("-10.000")),
                eq(new BigDecimal("80.000")), eq(new BigDecimal("70.000")),
                anyString()
        );
    }

    @Test
    void adjustBatchStock_increasesExhaustedBatchAndRestoresStock() {
        UUID batchUuid = UUID.randomUUID();
        UUID productUuid = UUID.randomUUID();
        LockedBatch lockedBatch = new LockedBatch(
                10L, batchUuid, 42L, productUuid,
                new BigDecimal("350.00"), new BigDecimal("480.00"),
                new BigDecimal("40.000"), new BigDecimal("0.000"), "EXHAUSTED"
        );
        InventoryStock productBefore = new InventoryStock(
                42L, productUuid, "BP-1", "PART-1", "Brake Pad A",
                new BigDecimal("25.000"), new BigDecimal("5.000"), "PCS"
        );

        when(repository.findProductIdByBatchUuid(batchUuid)).thenReturn(Optional.of(42L));
        when(inventoryRepository.findStockByIdForUpdate(42L)).thenReturn(Optional.of(productBefore));
        when(repository.lockBatchByUuidForUpdate(batchUuid)).thenReturn(Optional.of(lockedBatch));
        when(inventoryRepository.createAdjustment(any(), eq("Found stock"), eq(null))).thenReturn(100L);
        when(repository.findByUuid(batchUuid)).thenReturn(Optional.of(
                batchResponse(batchUuid, productUuid, "480.00", "40.000", "5.000", "ACTIVE")
        ));
        when(inventoryRepository.findStockById(42L)).thenReturn(Optional.of(productBefore));

        BatchStockOperationResponse res = service.adjustBatchStock(
                batchUuid,
                new BatchStockAdjustmentRequest("INCREASE", new BigDecimal("5.000"), "Found stock", null, productUuid)
        );

        assertEquals(new BigDecimal("5.000"), res.batchQtyAfter());
        verify(repository).updateBatchRemainingQtyByUuid(batchUuid, new BigDecimal("5.000"));
        verify(inventoryRepository).updateProductQuantity(42L, new BigDecimal("30.000"));
    }

    @Test
    void adjustBatchStock_rejectsInsufficientSelectedBatchWithoutFallback() {
        UUID batchUuid = UUID.randomUUID();
        UUID productUuid = UUID.randomUUID();
        LockedBatch lockedBatch = new LockedBatch(
                10L, batchUuid, 42L, productUuid,
                new BigDecimal("350.00"), new BigDecimal("480.00"),
                new BigDecimal("40.000"), new BigDecimal("4.000"), "ACTIVE"
        );
        InventoryStock productBefore = new InventoryStock(
                42L, productUuid, "BP-1", "PART-1", "Brake Pad A",
                new BigDecimal("50.000"), new BigDecimal("5.000"), "PCS"
        );

        when(repository.findProductIdByBatchUuid(batchUuid)).thenReturn(Optional.of(42L));
        when(inventoryRepository.findStockByIdForUpdate(42L)).thenReturn(Optional.of(productBefore));
        when(repository.lockBatchByUuidForUpdate(batchUuid)).thenReturn(Optional.of(lockedBatch));

        ApiException ex = assertThrows(ApiException.class, () -> service.adjustBatchStock(
                batchUuid,
                new BatchStockAdjustmentRequest("DECREASE", new BigDecimal("10.000"), "Damaged", null, productUuid)
        ));

        assertEquals(InventoryErrorCode.MRP_BATCH_INSUFFICIENT_STOCK, ex.getError());
        verify(repository, never()).updateBatchRemainingQtyByUuid(any(), any());
        verify(inventoryRepository, never()).updateProductQuantity(any(), any());
    }

    @Test
    void adjustBatchStock_rejectsBatchBelongingToAnotherProduct() {
        UUID batchUuid = UUID.randomUUID();
        UUID actualProductUuid = UUID.randomUUID();
        UUID wrongProductUuid = UUID.randomUUID();
        LockedBatch lockedBatch = new LockedBatch(
                10L, batchUuid, 42L, actualProductUuid,
                new BigDecimal("350.00"), new BigDecimal("480.00"),
                new BigDecimal("40.000"), new BigDecimal("40.000"), "ACTIVE"
        );
        InventoryStock productBefore = new InventoryStock(
                42L, actualProductUuid, "BP-1", "PART-1", "Brake Pad A",
                new BigDecimal("40.000"), new BigDecimal("5.000"), "PCS"
        );

        when(repository.findProductIdByBatchUuid(batchUuid)).thenReturn(Optional.of(42L));
        when(inventoryRepository.findStockByIdForUpdate(42L)).thenReturn(Optional.of(productBefore));
        when(repository.lockBatchByUuidForUpdate(batchUuid)).thenReturn(Optional.of(lockedBatch));

        ApiException ex = assertThrows(ApiException.class, () -> service.adjustBatchStock(
                batchUuid,
                new BatchStockAdjustmentRequest("DECREASE", new BigDecimal("1.000"), "Damaged", null, wrongProductUuid)
        ));

        assertEquals(InventoryErrorCode.MRP_BATCH_PRODUCT_MISMATCH, ex.getError());
        verify(repository, never()).updateBatchRemainingQtyByUuid(any(), any());
    }

    @Test
    void adjustBatchStock_rejectsZeroOrNegativeQuantityAndMissingBatch() {
        UUID batchUuid = UUID.randomUUID();

        ApiException zeroEx = assertThrows(ApiException.class, () -> service.adjustBatchStock(
                batchUuid,
                new BatchStockAdjustmentRequest("INCREASE", BigDecimal.ZERO, "Reason", null, null)
        ));
        assertEquals(InventoryErrorCode.INVALID_STOCK_QUANTITY, zeroEx.getError());

        when(repository.findProductIdByBatchUuid(batchUuid)).thenReturn(Optional.empty());
        ApiException missingEx = assertThrows(ApiException.class, () -> service.adjustBatchStock(
                batchUuid,
                new BatchStockAdjustmentRequest("INCREASE", BigDecimal.ONE, "Reason", null, null)
        ));
        assertEquals(InventoryErrorCode.MRP_BATCH_NOT_FOUND, missingEx.getError());
    }

    @Test
    void reconcileBatchStock_skipsWritesWhenEqualAndUpdatesWhenDifferent() {
        UUID batchUuid = UUID.randomUUID();
        UUID productUuid = UUID.randomUUID();
        LockedBatch lockedBatch = new LockedBatch(
                10L, batchUuid, 42L, productUuid,
                new BigDecimal("350.00"), new BigDecimal("480.00"),
                new BigDecimal("40.000"), new BigDecimal("40.000"), "ACTIVE"
        );
        InventoryStock productBefore = new InventoryStock(
                42L, productUuid, "BP-1", "PART-1", "Brake Pad A",
                new BigDecimal("80.000"), new BigDecimal("5.000"), "PCS"
        );

        when(repository.findProductIdByBatchUuid(batchUuid)).thenReturn(Optional.of(42L));
        when(inventoryRepository.findStockByIdForUpdate(42L)).thenReturn(Optional.of(productBefore));
        when(repository.lockBatchByUuidForUpdate(batchUuid)).thenReturn(Optional.of(lockedBatch));
        when(repository.findByUuid(batchUuid)).thenReturn(Optional.of(
                batchResponse(batchUuid, productUuid, "480.00", "40.000", "40.000", "ACTIVE")
        ));
        when(inventoryRepository.findStockById(42L)).thenReturn(Optional.of(productBefore));

        BatchStockOperationResponse noOp = service.reconcileBatchStock(
                batchUuid,
                new BatchStockReconciliationRequest(new BigDecimal("40.000"), "Cycle count", null, productUuid)
        );
        assertEquals(BigDecimal.ZERO, noOp.quantityChange());
        verify(repository, never()).updateBatchRemainingQtyByUuid(any(), any());

        when(inventoryRepository.createAdjustment(any(), eq("RECONCILIATION: Cycle count"), eq(null))).thenReturn(101L);
        BatchStockOperationResponse updated = service.reconcileBatchStock(
                batchUuid,
                new BatchStockReconciliationRequest(new BigDecimal("35.000"), "Cycle count", null, productUuid)
        );
        assertEquals(new BigDecimal("-5.000"), updated.quantityChange());
        verify(repository).updateBatchRemainingQtyByUuid(batchUuid, new BigDecimal("35.000"));
        verify(inventoryRepository).updateProductQuantity(42L, new BigDecimal("75.000"));
    }

    @Test
    void reconcileProductBatches_requiresAllBatchesAndAppliesExplicitCounts() {
        UUID productUuid = UUID.randomUUID();
        UUID batch1 = UUID.randomUUID();
        UUID batch2 = UUID.randomUUID();
        InventoryStock productBefore = new InventoryStock(
                42L, productUuid, "BP-1", "PART-1", "Brake Pad A",
                new BigDecimal("65.000"), new BigDecimal("5.000"), "PCS"
        );
        LockedBatch b1 = new LockedBatch(1L, batch1, 42L, productUuid, new BigDecimal("300.00"), new BigDecimal("450.00"), new BigDecimal("25.000"), new BigDecimal("25.000"), "ACTIVE");
        LockedBatch b2 = new LockedBatch(2L, batch2, 42L, productUuid, new BigDecimal("350.00"), new BigDecimal("480.00"), new BigDecimal("40.000"), new BigDecimal("40.000"), "ACTIVE");

        when(inventoryRepository.findStockByUuidForUpdate(productUuid)).thenReturn(Optional.of(productBefore));
        when(repository.lockProductBatchesForUpdate(42L)).thenReturn(List.of(b1, b2));

        // Missing batch2 must be rejected
        ApiException missingEx = assertThrows(ApiException.class, () -> service.reconcileProductBatches(
                productUuid,
                new ProductBatchReconciliationRequest(List.of(new BatchCountItem(batch1, new BigDecimal("20.000"))), "Monthly count", null)
        ));
        assertEquals(InventoryErrorCode.MRP_BATCH_REQUIRED, missingEx.getError());

        when(inventoryRepository.createAdjustment(any(), eq("RECONCILIATION: Monthly count"), eq(null))).thenReturn(102L);
        when(inventoryRepository.findStockByUuid(productUuid)).thenReturn(Optional.of(
                new InventoryStock(42L, productUuid, "BP-1", "PART-1", "Brake Pad A", new BigDecimal("60.000"), new BigDecimal("5.000"), "PCS")
        ));
        when(repository.findByProductUuid(productUuid)).thenReturn(List.of(
                batchResponse(batch1, productUuid, "450.00", "25.000", "25.000", "ACTIVE"),
                batchResponse(batch2, productUuid, "480.00", "40.000", "35.000", "ACTIVE")
        ));

        ProductMrpBatchesResponse res = service.reconcileProductBatches(
                productUuid,
                new ProductBatchReconciliationRequest(
                        List.of(
                                new BatchCountItem(batch1, new BigDecimal("25.000")),
                                new BatchCountItem(batch2, new BigDecimal("35.000"))
                        ),
                        "Monthly count",
                        null
                )
        );

        assertEquals(new BigDecimal("60.000"), res.totalBatchRemainingQty());
        verify(repository, never()).updateBatchRemainingQtyByUuid(eq(batch1), any());
        verify(repository).updateBatchRemainingQtyByUuid(batch2, new BigDecimal("35.000"));
        verify(inventoryRepository).updateProductQuantity(42L, new BigDecimal("60.000"));
    }

    private static MrpBatchResponse batchResponse(
            UUID batchUuid,
            UUID productUuid,
            String mrp,
            String received,
            String remaining,
            String status
    ) {
        return new MrpBatchResponse(
                batchUuid, productUuid, "BP-1", "PART-1", "Brake Pad A", "Bosch", "PCS",
                new BigDecimal(mrp), new BigDecimal("350.00"), BigDecimal.ZERO,
                "Supplier", LocalDate.now(), new BigDecimal(received), new BigDecimal(remaining),
                status, Instant.now()
        );
    }
}
