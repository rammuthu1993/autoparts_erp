package com.autoparts.erp.sales;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.service.CashRegisterService;
import com.autoparts.erp.inventory.service.InventoryService;
import com.autoparts.erp.sales.dto.*;
import com.autoparts.erp.sales.enums.PaymentMethod;
import com.autoparts.erp.sales.enums.SalesReturnStatus;
import com.autoparts.erp.sales.enums.SalesStatus;
import com.autoparts.erp.sales.enums.SupplyType;
import com.autoparts.erp.sales.model.Sales;
import com.autoparts.erp.sales.model.SalesProduct;
import com.autoparts.erp.sales.model.SalesRefund;
import com.autoparts.erp.sales.model.SalesReturn;
import com.autoparts.erp.sales.repository.SalesRepository;
import com.autoparts.erp.sales.repository.SalesReturnRepository;
import com.autoparts.erp.sales.serviceimpl.SalesReturnServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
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

class SalesReturnWorkflowTest {

    private SalesRepository salesRepository;
    private SalesReturnRepository returnRepository;
    private InventoryService inventoryService;
    private CashRegisterService cashRegisterService;
    private AuditLogService auditLogService;
    private CurrentUserService currentUserService;
    private SalesReturnServiceImpl service;

    @BeforeEach
    void setUp() {
        salesRepository = mock(SalesRepository.class);
        returnRepository = mock(SalesReturnRepository.class);
        inventoryService = mock(InventoryService.class);
        cashRegisterService = mock(CashRegisterService.class);
        auditLogService = mock(AuditLogService.class);
        currentUserService = mock(CurrentUserService.class);
        service = new SalesReturnServiceImpl(
                salesRepository, returnRepository, inventoryService,
                cashRegisterService, auditLogService, currentUserService, null
        );
        when(currentUserService.getCurrentUserId()).thenReturn(1L);
    }

    private Sales sampleSale(Long id, UUID uuid) {
        return new Sales(
                id, uuid, "INV-0001", 10L, "John Doe", "9999999999",
                LocalDate.now(), new BigDecimal("5000.00"), BigDecimal.ZERO, new BigDecimal("5000.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("5000.00"), new BigDecimal("5000.00"), BigDecimal.ZERO,
                SalesStatus.COMPLETED, null, null, OffsetDateTime.now(), OffsetDateTime.now()
        );
    }

    @Test
    void createReturnWithoutAmount_savesPendingReturnAndRestoresInventoryWithoutCashMovement() {
        UUID saleUuid = UUID.randomUUID();
        UUID salesProductUuid = UUID.randomUUID();
        Sales sale = sampleSale(1L, saleUuid);
        SalesProduct line = new SalesProduct(
                20L, salesProductUuid, 1L, 100L, UUID.randomUUID(), "BRK-01", "Brake Pad",
                new BigDecimal("5.000"), "PCS", new BigDecimal("1000.00"), BigDecimal.ZERO,
                new BigDecimal("5000.00"), "8708", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("5000.00"), OffsetDateTime.now()
        );

        when(salesRepository.findByUuidForUpdate(saleUuid)).thenReturn(Optional.of(sale));
        when(salesRepository.findProductsBySaleId(1L)).thenReturn(List.of(line));
        when(returnRepository.findReturnedProductsBySaleProductId(20L)).thenReturn(List.of());
        when(returnRepository.createReturn(any())).thenAnswer(inv -> {
            SalesReturn sr = inv.getArgument(0);
            return new SalesReturn(
                    55L, sr.uuid(), sr.saleId(), sr.returnDate(), sr.reason(), sr.notes(),
                    sr.subtotal(), sr.discountAmount(), sr.taxableAmount(), sr.cgstAmount(),
                    sr.sgstAmount(), sr.igstAmount(), sr.totalTaxAmount(), sr.totalReturnAmount(),
                    sr.status(), OffsetDateTime.now(), OffsetDateTime.now()
            );
        });
        when(returnRepository.getRefundedAmount(55L)).thenReturn(BigDecimal.ZERO);

        SalesReturnResponse response = service.createReturn(saleUuid, new SalesReturnRequest(
                "Wrong part", null,
                List.of(new SalesReturnProductRequest(salesProductUuid, new BigDecimal("2.000")))
        ));

        assertEquals(0, BigDecimal.ZERO.compareTo(response.totalReturnAmount()));
        assertEquals(SalesReturnStatus.RETURN_AMOUNT_PENDING, response.status());
        assertEquals("RETURN_AMOUNT_PENDING", response.amountStatus());
        verify(inventoryService).restoreStockFromSalesReturn(100L, new BigDecimal("2.000"), 55L);
        verifyNoInteractions(cashRegisterService);
    }

    @Test
    void setAndEditReturnAmount_updatesAmountAndBlocksAfterRefund() {
        UUID returnUuid = UUID.randomUUID();
        UUID saleUuid = UUID.randomUUID();
        Sales sale = sampleSale(1L, saleUuid);
        SalesReturn existing = new SalesReturn(
                55L, returnUuid, 1L, OffsetDateTime.now(), "Wrong part", null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                SalesReturnStatus.RETURN_AMOUNT_PENDING, OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(returnRepository.findReturnByUuidForUpdate(returnUuid)).thenReturn(Optional.of(existing));
        when(returnRepository.getRefundedAmount(55L)).thenReturn(BigDecimal.ZERO);
        when(salesRepository.findUuidById(1L)).thenReturn(Optional.of(saleUuid));
        when(salesRepository.findByUuid(saleUuid)).thenReturn(Optional.of(sale));

        SalesReturnResponse response = service.setReturnAmount(returnUuid, new BigDecimal("2000.00"));
        assertEquals(0, new BigDecimal("2000.00").compareTo(response.totalReturnAmount()));
        assertEquals(SalesReturnStatus.RETURN_AMOUNT_SET, response.status());
        assertEquals("RETURN_AMOUNT_SET", response.amountStatus());
        verifyNoInteractions(cashRegisterService);

        when(returnRepository.getRefundedAmount(55L)).thenReturn(new BigDecimal("500.00"));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.setReturnAmount(returnUuid, new BigDecimal("1800.00")));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void multiplePartialCashRefunds_recordCashOutAndTrackRemainingBalance() {
        UUID returnUuid = UUID.randomUUID();
        UUID saleUuid = UUID.randomUUID();
        Sales sale = sampleSale(1L, saleUuid);
        SalesReturn sr = new SalesReturn(
                55L, returnUuid, 1L, OffsetDateTime.now(), "Wrong part", null,
                new BigDecimal("5000.00"), BigDecimal.ZERO, new BigDecimal("5000.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("5000.00"), SalesReturnStatus.RETURN_AMOUNT_SET,
                OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(returnRepository.findReturnByUuidForUpdate(returnUuid)).thenReturn(Optional.of(sr));
        when(salesRepository.findUuidById(1L)).thenReturn(Optional.of(saleUuid));
        when(salesRepository.findByUuid(saleUuid)).thenReturn(Optional.of(sale));
        when(returnRepository.createRefund(any())).thenAnswer(inv -> inv.getArgument(0));
        when(returnRepository.getRefundedAmount(55L))
                .thenReturn(BigDecimal.ZERO)
                .thenReturn(new BigDecimal("2000.00"))
                .thenReturn(new BigDecimal("2000.00"))
                .thenReturn(new BigDecimal("3000.00"));

        SalesReturnResponse first = service.recordRefund(returnUuid, new SalesRefundRequest(
                PaymentMethod.CASH, new BigDecimal("2000.00"), "CASH-1", "Partial 1",
                FundType.PETTY_CASH, OffsetDateTime.now(), "idem-sr-1"
        ));
        assertEquals(SalesReturnStatus.PARTIALLY_REFUNDED, first.status());
        assertEquals(0, new BigDecimal("3000.00").compareTo(first.refundableAmount()));

        SalesReturnResponse second = service.recordRefund(returnUuid, new SalesRefundRequest(
                PaymentMethod.CASH, new BigDecimal("1000.00"), "CASH-2", "Partial 2",
                FundType.PETTY_CASH, OffsetDateTime.now(), "idem-sr-2"
        ));
        assertEquals(0, new BigDecimal("3000.00").compareTo(second.refundedAmount()));
        assertEquals(0, new BigDecimal("2000.00").compareTo(second.refundableAmount()));

        verify(cashRegisterService, times(2)).recordTransactionMovement(
                eq(FundType.PETTY_CASH),
                eq(CashMovementType.OUT),
                eq(CashMovementSourceType.SALES_REFUND),
                any(UUID.class),
                any(BigDecimal.class),
                anyString()
        );
    }

    @Test
    void validation_rejectsExcessRefundDuplicateSubmissionFutureDateAndNoCashSession() {
        UUID returnUuid = UUID.randomUUID();
        UUID saleUuid = UUID.randomUUID();
        Sales sale = sampleSale(1L, saleUuid);
        SalesReturn sr = new SalesReturn(
                55L, returnUuid, 1L, OffsetDateTime.now(), "Wrong part", null,
                new BigDecimal("1000.00"), BigDecimal.ZERO, new BigDecimal("1000.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("1000.00"), SalesReturnStatus.RETURN_AMOUNT_SET,
                OffsetDateTime.now(), OffsetDateTime.now()
        );

        when(returnRepository.findReturnByUuidForUpdate(returnUuid)).thenReturn(Optional.of(sr));
        when(salesRepository.findUuidById(1L)).thenReturn(Optional.of(saleUuid));
        when(salesRepository.findByUuid(saleUuid)).thenReturn(Optional.of(sale));
        when(returnRepository.getRefundedAmount(55L)).thenReturn(BigDecimal.ZERO);

        ResponseStatusException excessEx = assertThrows(ResponseStatusException.class, () ->
                service.recordRefund(returnUuid, new SalesRefundRequest(
                        PaymentMethod.CASH, new BigDecimal("1500.00"), null, null)));
        assertEquals(HttpStatus.BAD_REQUEST, excessEx.getStatusCode());

        ResponseStatusException futureEx = assertThrows(ResponseStatusException.class, () ->
                service.recordRefund(returnUuid, new SalesRefundRequest(
                        PaymentMethod.CASH, new BigDecimal("500.00"), null, null,
                        FundType.PETTY_CASH, OffsetDateTime.now().plusDays(2), "idem-future")));
        assertEquals(HttpStatus.BAD_REQUEST, futureEx.getStatusCode());

        when(returnRepository.findRefundByIdempotencyKey("dup-key")).thenReturn(Optional.of(UUID.randomUUID()));
        ResponseStatusException dupEx = assertThrows(ResponseStatusException.class, () ->
                service.recordRefund(returnUuid, new SalesRefundRequest(
                        PaymentMethod.CASH, new BigDecimal("500.00"), null, null,
                        FundType.PETTY_CASH, OffsetDateTime.now(), "dup-key")));
        assertEquals(HttpStatus.CONFLICT, dupEx.getStatusCode());

        when(returnRepository.createRefund(any())).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT, "No open Petty Cash session found."))
                .when(cashRegisterService)
                .recordTransactionMovement(eq(FundType.PETTY_CASH), any(), any(), any(), any(), any());
        ResponseStatusException noSessionEx = assertThrows(ResponseStatusException.class, () ->
                service.recordRefund(returnUuid, new SalesRefundRequest(
                        PaymentMethod.CASH, new BigDecimal("500.00"), null, null,
                        FundType.PETTY_CASH, OffsetDateTime.now(), "no-session-key")));
        assertEquals(HttpStatus.CONFLICT, noSessionEx.getStatusCode());
    }
}
