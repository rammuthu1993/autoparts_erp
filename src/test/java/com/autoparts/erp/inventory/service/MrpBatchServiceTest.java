package com.autoparts.erp.inventory.service;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.inventory.repository.MrpBatchRepository;
import com.autoparts.erp.inventory.repository.MrpBatchRepository.EditableBatch;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @InjectMocks
    private MrpBatchService service;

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
        MrpBatchResponse updatedResponse = new MrpBatchResponse(
                batchUuid, productUuid, "P-001", "PART-1", "Filter", "Bosch", "PCS",
                new BigDecimal("150.00"), new BigDecimal("100.00"), BigDecimal.ZERO,
                "Supplier", LocalDate.now(), new BigDecimal("15.000"), new BigDecimal("11.000"),
                "ACTIVE", Instant.now()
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
        MrpBatchResponse updatedResponse = new MrpBatchResponse(
                batchUuid, productUuid, "P-001", "PART-1", "Filter", "Bosch", "PCS",
                new BigDecimal("150.00"), new BigDecimal("100.00"), BigDecimal.ZERO,
                "Supplier", LocalDate.now(), new BigDecimal("7.000"), new BigDecimal("3.000"),
                "ACTIVE", Instant.now()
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

        verify(repository).updateBatchDetails(
                batchUuid,
                new BigDecimal("100.00"),
                new BigDecimal("150.00"),
                new BigDecimal("7.000"),
                new BigDecimal("3.000")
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
        MrpBatchResponse updatedResponse = new MrpBatchResponse(
                batchUuid, productUuid, "P-001", "PART-1", "Filter", "Bosch", "PCS",
                new BigDecimal("160.00"), new BigDecimal("105.00"), BigDecimal.ZERO,
                "Supplier", LocalDate.now(), new BigDecimal("10.000"), new BigDecimal("6.000"),
                "ACTIVE", Instant.now()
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
                org.mockito.ArgumentMatchers.any(),
                anyString()
        );
    }
}
