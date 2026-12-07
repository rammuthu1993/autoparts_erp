package com.autoparts.erp.purchase.returns;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.service.CashRegisterService;
import com.autoparts.erp.purchase.returns.dto.*;
import com.autoparts.erp.purchase.returns.enums.SupplierRefundPaymentMethod;
import com.autoparts.erp.purchase.returns.model.PurchaseReturn;
import com.autoparts.erp.purchase.returns.model.PurchaseReturnProduct;
import com.autoparts.erp.purchase.returns.model.SupplierCredit;
import com.autoparts.erp.purchase.returns.repository.PurchaseReturnRepository;
import com.autoparts.erp.purchase.returns.repository.PurchaseReturnRepository.OriginalPurchaseProduct;
import com.autoparts.erp.purchase.returns.repository.PurchaseReturnRepository.PurchaseInfo;
import com.autoparts.erp.purchase.returns.serviceimpl.PurchaseReturnServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PurchaseReturnWorkflowTest {

    private PurchaseReturnRepository repository;
    private CurrentUserService currentUserService;
    private CashRegisterService cashRegisterService;
    private AuditLogService auditLogService;
    private PurchaseReturnServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(PurchaseReturnRepository.class);
        currentUserService = mock(CurrentUserService.class);
        cashRegisterService = mock(CashRegisterService.class);
        auditLogService = mock(AuditLogService.class);
        service = new PurchaseReturnServiceImpl(repository, currentUserService, cashRegisterService, auditLogService);
        when(currentUserService.getCurrentUserId()).thenReturn(1L);
    }

    @Test
    void scenario1_createReturnWithoutAmount_savesPendingReturnWithoutCashOrCredit() {
        UUID purchaseUuid = UUID.randomUUID();
        UUID purchaseProductUuid = UUID.randomUUID();
        PurchaseInfo purchase = new PurchaseInfo(10L, purchaseUuid, 5L, "RECEIVED", "PUR-0010", new BigDecimal("5000.00"));
        OriginalPurchaseProduct line = new OriginalPurchaseProduct(
                20L, purchaseProductUuid, 100L, "BRK-01", "Brake Pad",
                new BigDecimal("5.000"), new BigDecimal("1000.00"),
                BigDecimal.ZERO, new BigDecimal("18.00"), BigDecimal.ZERO, new BigDecimal("5000.00")
        );

        when(repository.findPurchaseByUuidForUpdate(purchaseUuid)).thenReturn(Optional.of(purchase));
        when(repository.findPurchaseProducts(10L)).thenReturn(List.of(line));
        when(repository.getPreviouslyReturnedQuantity(20L)).thenReturn(BigDecimal.ZERO);
        when(repository.getPreviouslyReturnedAmount(eq(20L), anyString())).thenReturn(BigDecimal.ZERO);
        when(repository.generateReturnNumber()).thenReturn("PR-0001");
        when(repository.getProductQuantityForUpdate(100L)).thenReturn(new BigDecimal("10.000"));
        when(repository.calculatePurchaseReturnStatus(10L)).thenReturn("PARTIALLY_RETURNED");
        when(repository.findPurchaseById(10L)).thenReturn(Optional.of(purchase));
        when(repository.findSupplierNameById(5L)).thenReturn(Optional.of("Bosch Auto"));
        when(repository.findPurchaseProductUuidById(20L)).thenReturn(Optional.of(purchaseProductUuid));
        when(repository.createReturn(any())).thenAnswer(inv -> {
            PurchaseReturn pr = inv.getArgument(0);
            PurchaseReturn saved = new PurchaseReturn(
                    77L, pr.uuid(), pr.returnNumber(), pr.purchaseId(), pr.returnDate(),
                    pr.reason(), pr.notes(), pr.subtotal(), pr.discountTotal(), pr.taxTotal(),
                    pr.totalReturnAmount(), pr.returnStatus(), OffsetDateTime.now(), OffsetDateTime.now()
            );
            when(repository.findReturnByUuid(pr.uuid())).thenReturn(Optional.of(saved));
            when(repository.findReturnProducts(77L)).thenReturn(List.of(
                    new PurchaseReturnProduct(1L, UUID.randomUUID(), 77L, 20L, 100L, "BRK-01", "Brake Pad",
                            new BigDecimal("2.000"), new BigDecimal("1000.00"), BigDecimal.ZERO,
                            new BigDecimal("18.00"), BigDecimal.ZERO, new BigDecimal("2000.00"))
            ));
            return saved;
        });

        PurchaseReturnRequest request = new PurchaseReturnRequest(
                "Damaged in transit",
                null,
                List.of(new PurchaseReturnProductRequest(purchaseProductUuid, new BigDecimal("2.000"))),
                null,
                BigDecimal.ZERO,
                null,
                null,
                null,
                null
        );

        PurchaseReturnResponse response = service.createReturn(purchaseUuid, request);

        assertEquals(0, BigDecimal.ZERO.compareTo(response.totalReturnAmount()));
        assertEquals("RETURN_AMOUNT_PENDING", response.amountStatus());
        assertEquals("RETURN_AMOUNT_PENDING", response.returnStatus());
        assertNull(response.supplierCredit());
        verify(repository, never()).createSupplierCredit(any(), anyLong(), any());
        verifyNoInteractions(cashRegisterService);
        verify(repository).updatePurchaseReturnStatus(10L, "PARTIALLY_RETURNED");
        verify(repository).decreaseProductQuantity(100L, new BigDecimal("2.000"));
    }

    @Test
    void scenario2_setAndEditReturnAmount_updatesCreditWithoutCashMovementAndBlocksAfterSettlement() {
        UUID returnUuid = UUID.randomUUID();
        UUID creditUuid = UUID.randomUUID();
        UUID purchaseUuid = UUID.randomUUID();
        PurchaseInfo purchase = new PurchaseInfo(10L, purchaseUuid, 5L, "RECEIVED", "PUR-0010", new BigDecimal("5000.00"));
        PurchaseReturn existing = new PurchaseReturn(
                77L, returnUuid, "PR-0001", 10L, OffsetDateTime.now(),
                "Damaged", null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, "RETURN_AMOUNT_PENDING", OffsetDateTime.now(), OffsetDateTime.now()
        );
        PurchaseReturn updated = new PurchaseReturn(
                77L, returnUuid, "PR-0001", 10L, existing.returnDate(),
                "Damaged", null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("5000.00"), "RETURN_AMOUNT_SET", existing.createdAt(), OffsetDateTime.now()
        );
        SupplierCredit credit = new SupplierCredit(
                88L, creditUuid, 77L, "CN-001", OffsetDateTime.now(),
                new BigDecimal("5000.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("5000.00"), OffsetDateTime.now()
        );

        when(repository.findReturnByUuidForUpdate(returnUuid)).thenReturn(Optional.of(existing));
        when(repository.findCreditByReturnId(77L)).thenReturn(Optional.empty()).thenReturn(Optional.of(credit));
        when(repository.findReturnByUuid(returnUuid)).thenReturn(Optional.of(updated));
        when(repository.findPurchaseById(10L)).thenReturn(Optional.of(purchase));
        when(repository.findReturnProducts(77L)).thenReturn(List.of());
        when(repository.findCreditByUuid(creditUuid)).thenReturn(Optional.of(credit));
        when(repository.findReturnUuidById(77L)).thenReturn(Optional.of(returnUuid));
        when(repository.getRefundedAmount(88L)).thenReturn(BigDecimal.ZERO);
        when(repository.getAppliedAmount(88L)).thenReturn(BigDecimal.ZERO);

        PurchaseReturnResponse response = service.setReturnAmount(returnUuid, new BigDecimal("5000.00"));

        assertEquals(0, new BigDecimal("5000.00").compareTo(response.totalReturnAmount()));
        assertEquals("RETURN_AMOUNT_SET", response.amountStatus());
        verify(repository).updateReturnAmount(77L, new BigDecimal("5000.00"));
        verify(repository).createSupplierCredit(any(), eq(77L), eq(new BigDecimal("5000.00")));
        verifyNoInteractions(cashRegisterService);

        // Now simulate a partial refund already recorded -> editing amount must be rejected
        when(repository.findCreditByReturnId(77L)).thenReturn(Optional.of(credit));
        when(repository.getRefundedAmount(88L)).thenReturn(new BigDecimal("2000.00"));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.setReturnAmount(returnUuid, new BigDecimal("4500.00")));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void scenarios3And4_multiplePartialCashRefunds_recordCashInAndTrackRemainingBalance() {
        UUID creditUuid = UUID.randomUUID();
        UUID returnUuid = UUID.randomUUID();
        SupplierCredit credit = new SupplierCredit(
                88L, creditUuid, 77L, "CN-001", OffsetDateTime.now(),
                new BigDecimal("5000.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("5000.00"), OffsetDateTime.now()
        );

        when(repository.findCreditByUuidForUpdate(creditUuid)).thenReturn(Optional.of(credit));
        when(repository.findCreditByUuid(creditUuid)).thenReturn(Optional.of(credit));
        when(repository.findReturnUuidById(77L)).thenReturn(Optional.of(returnUuid));
        when(repository.getAppliedAmount(88L)).thenReturn(BigDecimal.ZERO);
        when(repository.getRefundedAmount(88L))
                .thenReturn(BigDecimal.ZERO)
                .thenReturn(new BigDecimal("2000.00"))
                .thenReturn(new BigDecimal("2000.00"))
                .thenReturn(new BigDecimal("3000.00"));

        SupplierCreditResponse first = service.recordRefund(creditUuid, new SupplierRefundRequest(
                SupplierRefundPaymentMethod.CASH, FundType.PETTY_CASH, new BigDecimal("2000.00"),
                OffsetDateTime.now().minusDays(1), "CASH-1", "First partial refund", "idem-1"
        ));
        assertEquals(0, new BigDecimal("2000.00").compareTo(first.refundedAmount()));
        assertEquals(0, new BigDecimal("3000.00").compareTo(first.availableAmount()));
        assertEquals("PARTIALLY_USED", first.status());

        SupplierCreditResponse second = service.recordRefund(creditUuid, new SupplierRefundRequest(
                SupplierRefundPaymentMethod.CASH, FundType.PETTY_CASH, new BigDecimal("1000.00"),
                OffsetDateTime.now(), "CASH-2", "Second partial refund", "idem-2"
        ));
        assertEquals(0, new BigDecimal("3000.00").compareTo(second.refundedAmount()));
        assertEquals(0, new BigDecimal("2000.00").compareTo(second.availableAmount()));

        verify(cashRegisterService, times(2)).recordTransactionMovement(
                eq(FundType.PETTY_CASH),
                eq(CashMovementType.IN),
                eq(CashMovementSourceType.SUPPLIER_REFUND),
                any(UUID.class),
                any(BigDecimal.class),
                anyString()
        );
    }

    @Test
    void scenario5_bankRefund_postsToAccountFundWithoutTouchingPettyCash() {
        UUID creditUuid = UUID.randomUUID();
        UUID returnUuid = UUID.randomUUID();
        SupplierCredit credit = new SupplierCredit(
                88L, creditUuid, 77L, "CN-001", OffsetDateTime.now(),
                new BigDecimal("5000.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("5000.00"), OffsetDateTime.now()
        );
        when(repository.findCreditByUuidForUpdate(creditUuid)).thenReturn(Optional.of(credit));
        when(repository.findCreditByUuid(creditUuid)).thenReturn(Optional.of(credit));
        when(repository.findReturnUuidById(77L)).thenReturn(Optional.of(returnUuid));
        when(repository.getRefundedAmount(88L)).thenReturn(BigDecimal.ZERO).thenReturn(new BigDecimal("5000.00"));
        when(repository.getAppliedAmount(88L)).thenReturn(BigDecimal.ZERO);

        SupplierCreditResponse resp = service.recordRefund(creditUuid, new SupplierRefundRequest(
                SupplierRefundPaymentMethod.BANK, null, new BigDecimal("5000.00"), "NEFT-99", "Bank transfer"
        ));

        assertEquals(0, BigDecimal.ZERO.compareTo(resp.availableAmount()));
        assertEquals("SETTLED", resp.status());
        verify(cashRegisterService).recordTransactionMovement(
                eq(FundType.ACCOUNT),
                eq(CashMovementType.IN),
                eq(CashMovementSourceType.SUPPLIER_REFUND),
                any(UUID.class),
                eq(new BigDecimal("5000.00")),
                contains("BANK")
        );
        verify(cashRegisterService, never()).recordTransactionMovement(
                eq(FundType.PETTY_CASH), any(), any(), any(), any(), any()
        );
    }

    @Test
    void scenario6_applySupplierCredit_adjustsPayableWithoutCashOrBankMovement() {
        UUID creditUuid = UUID.randomUUID();
        UUID returnUuid = UUID.randomUUID();
        UUID targetPurchaseUuid = UUID.randomUUID();
        SupplierCredit credit = new SupplierCredit(
                88L, creditUuid, 77L, "CN-001", OffsetDateTime.now(),
                new BigDecimal("5000.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("5000.00"), OffsetDateTime.now()
        );
        PurchaseInfo origPurchase = new PurchaseInfo(10L, UUID.randomUUID(), 5L, "RECEIVED", "PUR-0010", new BigDecimal("5000.00"));
        PurchaseInfo targetPurchase = new PurchaseInfo(11L, targetPurchaseUuid, 5L, "RECEIVED", "PUR-0011", new BigDecimal("8000.00"));

        when(repository.findCreditByUuidForUpdate(creditUuid)).thenReturn(Optional.of(credit));
        when(repository.findPurchaseForCreditByReturnId(77L)).thenReturn(Optional.of(origPurchase));
        when(repository.findPurchaseByUuidForUpdateForCredit(targetPurchaseUuid)).thenReturn(Optional.of(targetPurchase));
        when(repository.getRefundedAmount(88L)).thenReturn(BigDecimal.ZERO);
        when(repository.getAppliedAmount(88L)).thenReturn(BigDecimal.ZERO).thenReturn(new BigDecimal("5000.00"));
        when(repository.getPurchasePaidAmount(11L)).thenReturn(BigDecimal.ZERO);
        when(repository.getPurchaseCreditAppliedAmount(11L)).thenReturn(BigDecimal.ZERO);
        when(repository.findCreditByUuid(creditUuid)).thenReturn(Optional.of(credit));
        when(repository.findReturnUuidById(77L)).thenReturn(Optional.of(returnUuid));

        SupplierCreditResponse resp = service.applyCredit(creditUuid,
                new SupplierCreditApplicationRequest(targetPurchaseUuid, new BigDecimal("5000.00")));

        assertEquals(0, new BigDecimal("5000.00").compareTo(resp.appliedAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(resp.availableAmount()));
        verify(repository).createCreditApplication(any(), eq(88L), eq(11L), eq(new BigDecimal("5000.00")), eq(1L));
        verify(repository).updateReturnStatus(77L, "SUPPLIER_CREDITED");
        verifyNoInteractions(cashRegisterService);
    }

    @Test
    void scenario8_validation_rejectsExcessRefundDuplicateSubmissionClosedCashSessionAndExcessQuantity() {
        UUID creditUuid = UUID.randomUUID();
        SupplierCredit credit = new SupplierCredit(
                88L, creditUuid, 77L, "CN-001", OffsetDateTime.now(),
                new BigDecimal("1000.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("1000.00"), OffsetDateTime.now()
        );
        when(repository.findCreditByUuidForUpdate(creditUuid)).thenReturn(Optional.of(credit));
        when(repository.getRefundedAmount(88L)).thenReturn(BigDecimal.ZERO);
        when(repository.getAppliedAmount(88L)).thenReturn(BigDecimal.ZERO);

        // 1. Refund exceeding outstanding
        ResponseStatusException excessEx = assertThrows(ResponseStatusException.class, () ->
                service.recordRefund(creditUuid, new SupplierRefundRequest(
                        SupplierRefundPaymentMethod.CASH, new BigDecimal("1500.00"), null, null)));
        assertEquals(HttpStatus.BAD_REQUEST, excessEx.getStatusCode());

        // 2. Duplicate submission via idempotencyKey
        when(repository.findRefundByIdempotencyKey("dup-key")).thenReturn(Optional.of(UUID.randomUUID()));
        ResponseStatusException dupEx = assertThrows(ResponseStatusException.class, () ->
                service.recordRefund(creditUuid, new SupplierRefundRequest(
                        SupplierRefundPaymentMethod.CASH, FundType.PETTY_CASH, new BigDecimal("500.00"),
                        null, null, null, "dup-key")));
        assertEquals(HttpStatus.CONFLICT, dupEx.getStatusCode());

        // 3. No open cash session
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT, "No open Petty Cash session found."))
                .when(cashRegisterService)
                .recordTransactionMovement(eq(FundType.PETTY_CASH), any(), any(), any(), any(), any());
        ResponseStatusException noSessionEx = assertThrows(ResponseStatusException.class, () ->
                service.recordRefund(creditUuid, new SupplierRefundRequest(
                        SupplierRefundPaymentMethod.CASH, FundType.PETTY_CASH, new BigDecimal("500.00"), null, null)));
        assertEquals(HttpStatus.CONFLICT, noSessionEx.getStatusCode());

        // 4. Excess return quantity
        UUID purchaseUuid = UUID.randomUUID();
        UUID purchaseProductUuid = UUID.randomUUID();
        PurchaseInfo purchase = new PurchaseInfo(10L, purchaseUuid, 5L, "RECEIVED", "PUR-0010", new BigDecimal("5000.00"));
        OriginalPurchaseProduct line = new OriginalPurchaseProduct(
                20L, purchaseProductUuid, 100L, "BRK-01", "Brake Pad",
                new BigDecimal("5.000"), new BigDecimal("1000.00"),
                BigDecimal.ZERO, new BigDecimal("18.00"), BigDecimal.ZERO, new BigDecimal("5000.00")
        );
        when(repository.findPurchaseByUuidForUpdate(purchaseUuid)).thenReturn(Optional.of(purchase));
        when(repository.findPurchaseProducts(10L)).thenReturn(List.of(line));
        when(repository.getPreviouslyReturnedQuantity(20L)).thenReturn(new BigDecimal("4.000"));
        ResponseStatusException qtyEx = assertThrows(ResponseStatusException.class, () ->
                service.createReturn(purchaseUuid, new PurchaseReturnRequest(
                        "Damaged", null,
                        List.of(new PurchaseReturnProductRequest(purchaseProductUuid, new BigDecimal("2.000"))),
                        null, BigDecimal.ZERO, null, null, null, null)));
        assertEquals(HttpStatus.BAD_REQUEST, qtyEx.getStatusCode());
    }
}
