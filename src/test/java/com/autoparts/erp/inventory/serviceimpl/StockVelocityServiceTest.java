package com.autoparts.erp.inventory.serviceimpl;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.inventory.dto.StockVelocityResponse;
import com.autoparts.erp.inventory.repository.InventoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("Stock Velocity Service Unit Tests")
class StockVelocityServiceTest {

    private InventoryRepository repository;
    private AuditLogService auditLogService;
    private InventoryServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(InventoryRepository.class);
        auditLogService = mock(AuditLogService.class);
        service = new InventoryServiceImpl(repository, auditLogService, "Asia/Kolkata");
    }

    @Test
    @DisplayName("Should calculate equivalent previous period and clamp pagination for Stock Velocity")
    void calculatesEquivalentPreviousPeriodAndClampsPagination() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);

        StockVelocityResponse expected = new StockVelocityResponse(
                from, to, LocalDate.of(2026, 10, 2), LocalDate.of(2026, 10, 31),
                30L, OffsetDateTime.now(), "rules",
                new StockVelocityResponse.VelocitySummary(10, BigDecimal.TEN, BigDecimal.TEN, 2, 3, 2, 3, 0, 1, 1, 2),
                List.of(), 0, 100, 0, 0
        );

        when(repository.getStockVelocity(
                eq(from), eq(to), any(), any(),
                eq(LocalDate.of(2026, 10, 2)), eq(LocalDate.of(2026, 10, 31)), any(), any(),
                eq(30L), eq("Asia/Kolkata"), eq("brake"), isNull(), isNull(), eq(true),
                eq("LOW"), eq("FAST_MOVING"), eq("revenueDesc"), eq(0), eq(100), eq(false)
        )).thenReturn(expected);

        StockVelocityResponse actual = service.getStockVelocity(
                from, to, "  brake  ", null, null, true, "LOW", "FAST_MOVING", "revenueDesc", -2, 500, false
        );

        assertEquals(30L, actual.periodDays());
        assertEquals(LocalDate.of(2026, 10, 2), actual.previousFromDate());
    }

    @Test
    @DisplayName("Should reject invalid date range where fromDate is after toDate")
    void rejectsInvalidDateRange() {
        assertThrows(ResponseStatusException.class, () ->
                service.getStockVelocity(
                        LocalDate.of(2026, 12, 10),
                        LocalDate.of(2026, 12, 1),
                        null, null, null, null, null, null, "unitsSoldDesc", 0, 20, false
                )
        );
    }

    @Test
    @DisplayName("Should throw 404 when product velocity detail is not found")
    void throwsNotFoundForMissingProductDetail() {
        UUID missing = UUID.randomUUID();
        when(repository.getProductVelocityDetail(
                eq(missing), any(), any(), any(), any(), any(), any(), any(), any(), anyLong(), anyString()
        )).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class, () ->
                service.getProductVelocityDetail(missing, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))
        );
    }

    @Test
    @DisplayName("Should request up to 5000 rows when exportAll is true")
    void exportAllBypassesPageSizeCap() {
        LocalDate from = LocalDate.of(2026, 6, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);
        when(repository.getStockVelocity(
                eq(from), eq(to), any(), any(), any(), any(), any(), any(),
                anyLong(), eq("Asia/Kolkata"), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), eq("unitsSoldDesc"), eq(0), eq(5000), eq(true)
        )).thenReturn(new StockVelocityResponse(
                from, to, from.minusDays(183), from.minusDays(1), 183L, OffsetDateTime.now(), "rules",
                new StockVelocityResponse.VelocitySummary(0, BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, 0, 0, 0, 0, 0, 0),
                List.of(), 0, 5000, 0, 1
        ));

        StockVelocityResponse res = service.getStockVelocity(
                from, to, null, null, null, null, null, null, "unitsSoldDesc", 3, 20, true
        );
        assertEquals(5000, res.size());
        assertEquals(0, res.page());
    }

    @Test
    @DisplayName("Should default 12-month window, trim search, and clamp pagination for procurement intelligence")
    void procurementIntelligenceDefaultsAndClamping() {
        UUID productUuid = UUID.randomUUID();
        StockVelocityResponse.ProcurementInsights insights = new StockVelocityResponse.ProcurementInsights(
                "Apex Auto", LocalDate.of(2026, 11, 20),
                new BigDecimal("255.00"), new BigDecimal("300.90"),
                new BigDecimal("10"), new BigDecimal("250.00"),
                new BigDecimal("240.00"), new BigDecimal("270.00"), "Apex Auto",
                2L, 3L, "STABLE", new BigDecimal("44.44"),
                "Historical rates are not live quotations."
        );
        StockVelocityResponse.ProductProcurementResponse expected = new StockVelocityResponse.ProductProcurementResponse(
                productUuid, LocalDate.now().minusMonths(12).plusDays(1), LocalDate.now(),
                insights, List.of(), List.of(), List.of(), 0, 100, 0, 0
        );

        when(repository.getProductProcurementIntelligence(
                eq(productUuid), any(LocalDate.class), any(LocalDate.class),
                isNull(), eq("INV-10"), eq("purchaseDateDesc"), eq(0), eq(100), eq(false)
        )).thenReturn(Optional.of(expected));

        StockVelocityResponse.ProductProcurementResponse actual = service.getProductProcurementIntelligence(
                productUuid, null, null, null, "  INV-10  ", "purchaseDateDesc", -1, 500, false
        );

        assertEquals(productUuid, actual.productUuid());
        assertEquals("Apex Auto", actual.insights().lowestHistoricalSupplier());
    }

    @Test
    @DisplayName("Should request up to 5000 rows when procurement exportAll is true")
    void procurementExportAllBypassesPageSizeCap() {
        UUID productUuid = UUID.randomUUID();
        LocalDate from = LocalDate.of(2026, 1, 1);
        LocalDate to = LocalDate.of(2026, 12, 1);
        StockVelocityResponse.ProductProcurementResponse expected = new StockVelocityResponse.ProductProcurementResponse(
                productUuid, from, to,
                new StockVelocityResponse.ProcurementInsights(null, null, null, null, null, null, null, null, null, 0L, 0L, "NO_DATA", null, "note"),
                List.of(), List.of(), List.of(), 0, 5000, 0, 0
        );

        when(repository.getProductProcurementIntelligence(
                eq(productUuid), eq(from), eq(to), isNull(), isNull(), eq("rateAsc"), eq(0), eq(5000), eq(true)
        )).thenReturn(Optional.of(expected));

        StockVelocityResponse.ProductProcurementResponse res = service.getProductProcurementIntelligence(
                productUuid, from, to, null, "   ", "rateAsc", 4, 10, true
        );
        assertEquals(5000, res.size());
    }

    @Test
    @DisplayName("Should reject invalid date range and throw 404 when product is missing for procurement intelligence")
    void procurementValidationAndNotFound() {
        UUID productUuid = UUID.randomUUID();
        assertThrows(ResponseStatusException.class, () ->
                service.getProductProcurementIntelligence(
                        productUuid, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1),
                        null, null, "purchaseDateDesc", 0, 10, false
                )
        );

        when(repository.getProductProcurementIntelligence(
                eq(productUuid), any(), any(), any(), any(), any(), anyInt(), anyInt(), anyBoolean()
        )).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class, () ->
                service.getProductProcurementIntelligence(
                        productUuid, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 1),
                        null, null, "purchaseDateDesc", 0, 10, false
                )
        );
    }

    @Test
    @DisplayName("Should default 12-month window and clamp pagination for supplier-product matrix")
    void supplierProductMatrixDefaultsAndValidation() {
        StockVelocityResponse.SupplierProductMatrixResponse expected = new StockVelocityResponse.SupplierProductMatrixResponse(
                LocalDate.now().minusMonths(12), LocalDate.now(), List.of(), 0, 100, 0, 0
        );

        when(repository.getSupplierProductMatrix(
                any(LocalDate.class), any(LocalDate.class), isNull(), isNull(), isNull(), isNull(),
                eq("brake"), eq("productAsc"), eq(0), eq(100)
        )).thenReturn(expected);

        StockVelocityResponse.SupplierProductMatrixResponse actual = service.getSupplierProductMatrix(
                null, null, null, null, null, null, "  brake  ", "productAsc", -2, 500
        );
        assertEquals(100, actual.size());

        assertThrows(ResponseStatusException.class, () ->
                service.getSupplierProductMatrix(
                        LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1),
                        null, null, null, null, null, "productAsc", 0, 20
                )
        );
    }

    @Test
    @DisplayName("Should forward supplierCountDesc sorting and preserve lifetime supplierCount and brand metadata")
    void forwardsSupplierCountSortAndBrandMetadata() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);
        UUID brandUuid = UUID.randomUUID();

        StockVelocityResponse.ProductVelocityItem item = new StockVelocityResponse.ProductVelocityItem(
                UUID.randomUUID(), "GAP-0001", "BP-100", null, "Brake Pad",
                UUID.randomUUID(), "Brakes", brandUuid, "Bosch", "PCS", true,
                new BigDecimal("450"), new BigDecimal("300"), new BigDecimal("10"), new BigDecimal("5"),
                new BigDecimal("20"), new BigDecimal("9000"), new BigDecimal("0.67"), 10L,
                new BigDecimal("15"), new BigDecimal("5"), new BigDecimal("33.33"), "INCREASING",
                new BigDecimal("14.9"), LocalDate.of(2026, 12, 15), "FAST_MOVING", "LOW", true,
                null, new BigDecimal("5"), new BigDecimal("5"), BigDecimal.ZERO, new BigDecimal("15"),
                UUID.randomUUID(), "Supplier B", 3L,
                new BigDecimal("30"), new BigDecimal("20"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                LocalDate.of(2026, 11, 29), LocalDate.of(2026, 1, 1)
        );

        StockVelocityResponse expected = new StockVelocityResponse(
                from, to, LocalDate.of(2026, 10, 2), LocalDate.of(2026, 10, 31),
                30L, OffsetDateTime.now(), "rules",
                new StockVelocityResponse.VelocitySummary(1, new BigDecimal("20"), new BigDecimal("9000"), 1, 0, 0, 0, 0, 1, 0, 1),
                List.of(item), 0, 20, 1, 1
        );

        when(repository.getStockVelocity(
                eq(from), eq(to), any(), any(), any(), any(), any(), any(),
                eq(30L), eq("Asia/Kolkata"), isNull(), isNull(), eq(brandUuid), eq(true),
                isNull(), isNull(), eq("supplierCountDesc"), eq(0), eq(20), eq(false)
        )).thenReturn(expected);

        StockVelocityResponse actual = service.getStockVelocity(
                from, to, null, null, brandUuid, true, null, null, "supplierCountDesc", 0, 20, false
        );

        assertEquals(1, actual.items().size());
        assertEquals("Bosch", actual.items().get(0).brandName());
        assertEquals(3L, actual.items().get(0).supplierCount());
    }
}
