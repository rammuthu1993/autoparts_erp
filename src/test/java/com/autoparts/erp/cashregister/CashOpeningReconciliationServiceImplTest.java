package com.autoparts.erp.cashregister;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.auth.service.PermissionService;
import com.autoparts.erp.cashregister.dto.CashOpeningReconciliationResponse;
import com.autoparts.erp.cashregister.dto.CashReconciliationSettingsDto;
import com.autoparts.erp.cashregister.dto.OpeningReconciliationPreviewResponse;
import com.autoparts.erp.cashregister.dto.ReconciledOpenSessionRequest;
import com.autoparts.erp.cashregister.dto.ReconciledOpenSessionResponse;
import com.autoparts.erp.cashregister.dto.RejectOpeningReconciliationRequest;
import com.autoparts.erp.cashregister.enums.CashSessionStatus;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.model.CashRegister;
import com.autoparts.erp.cashregister.model.CashRegisterSession;
import com.autoparts.erp.cashregister.repository.CashOpeningReconciliationRepository;
import com.autoparts.erp.cashregister.repository.CashRegisterRepository;
import com.autoparts.erp.cashregister.serviceimpl.CashOpeningReconciliationServiceImpl;
import com.autoparts.erp.common.exception.ClientValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.springframework.security.core.Authentication;
@ExtendWith(MockitoExtension.class)
class CashOpeningReconciliationServiceImplTest {

    @Mock
    private CashOpeningReconciliationRepository reconciliationRepository;
    @Mock
    private CashRegisterRepository cashRegisterRepository;
    @Mock
    private CurrentUserService currentUserService;
    @Mock
    private PermissionService permissionService;
    @Mock
    private AuditLogService auditLogService;

    private CashOpeningReconciliationServiceImpl service;

    private final UUID registerUuid = UUID.randomUUID();
    private final CashRegister register = new CashRegister(1L, registerUuid, "REG-01", "Main Billing Counter", null, true, OffsetDateTime.now(), OffsetDateTime.now());
    private final LocalDate today = LocalDate.of(2026, 12, 6);

    @BeforeEach
    void setUp() {
        service = new CashOpeningReconciliationServiceImpl(
                reconciliationRepository,
                cashRegisterRepository,
                currentUserService,
                permissionService,
                auditLogService,
                "Asia/Kolkata"
        );
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("cashier1", "pass", "ROLE_CASHIER"));
        lenient().when(currentUserService.getCurrentUserId()).thenReturn(10L);
        lenient().when(cashRegisterRepository.findRegisterByUuid(registerUuid)).thenReturn(Optional.of(register));
        lenient().when(cashRegisterRepository.findOpenSessionForUpdate(registerUuid, FundType.PETTY_CASH)).thenReturn(Optional.empty());
        lenient().when(reconciliationRepository.findPendingForRegisterFundDate(1L, FundType.PETTY_CASH, today)).thenReturn(Optional.empty());
        lenient().when(reconciliationRepository.getSettings()).thenReturn(new CashReconciliationSettingsDto(new BigDecimal("100.00"), true, Instant.now(), "admin"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void matchedOpening3000Vs3000OpensSessionDirectly() {
        mockPreviousClosing(new BigDecimal("3000.00"));
        mockOpenSession(new BigDecimal("3000.00"));
        mockCreateReconciliation("MATCHED", "NOT_REQUIRED", new BigDecimal("3000.00"), new BigDecimal("3000.00"), BigDecimal.ZERO, 99L);

        ReconciledOpenSessionResponse res = service.openSessionWithReconciliation(
                registerUuid,
                new ReconciledOpenSessionRequest(new BigDecimal("3000.00"), null, FundType.PETTY_CASH, today, null, null, null, null)
        );

        assertTrue(res.opened());
        assertFalse(res.approvalRequired());
        assertEquals("MATCHED", res.reconciliation().varianceType());
        assertEquals(0, res.reconciliation().differenceAmount().compareTo(BigDecimal.ZERO));
    }

    @Test
    void shortageAboveToleranceRequiresManagerApprovalAndLeavesSessionClosed() {
        mockPreviousClosing(new BigDecimal("3000.00"));
        when(permissionService.hasPermission(any(Authentication.class), eq("CASH_REGISTER.APPROVE_VARIANCE"))).thenReturn(false);
        mockCreateReconciliation("SHORTAGE", "PENDING_APPROVAL", new BigDecimal("3000.00"), new BigDecimal("2500.00"), new BigDecimal("-500.00"), null);

        ReconciledOpenSessionResponse res = service.openSessionWithReconciliation(
                registerUuid,
                new ReconciledOpenSessionRequest(new BigDecimal("2500.00"), null, FundType.PETTY_CASH, today, "HANDOVER_DISCREPANCY", "Shortage counted at morning shift handover", null, null)
        );

        assertFalse(res.opened());
        assertTrue(res.approvalRequired());
        assertNull(res.session());
        assertEquals("SHORTAGE", res.reconciliation().varianceType());
        assertEquals("PENDING_APPROVAL", res.reconciliation().approvalStatus());
        verify(cashRegisterRepository, never()).openSession(any(), any(), any(), any(), any());
    }

    @Test
    void excessWithinToleranceOpensImmediatelyWithMandatoryReason() {
        mockPreviousClosing(new BigDecimal("3000.00"));
        mockOpenSession(new BigDecimal("3050.00"));
        mockCreateReconciliation("EXCESS", "NOT_REQUIRED", new BigDecimal("3000.00"), new BigDecimal("3050.00"), new BigDecimal("50.00"), 101L);

        ReconciledOpenSessionResponse res = service.openSessionWithReconciliation(
                registerUuid,
                new ReconciledOpenSessionRequest(new BigDecimal("3050.00"), null, FundType.PETTY_CASH, today, "COUNTED_INCORRECTLY", "Extra Rs 50 note found in drawer", null, null)
        );

        assertTrue(res.opened());
        assertFalse(res.approvalRequired());
        assertEquals("EXCESS", res.reconciliation().varianceType());
    }

    @Test
    void missingPreviousClosingDefaultsExpectedOpeningToZero() {
        when(reconciliationRepository.findLatestClosedSession(eq(1L), eq(FundType.ACCOUNT), any())).thenReturn(Optional.empty());
        when(reconciliationRepository.findLatestForRegisterFundDate(1L, FundType.ACCOUNT, today)).thenReturn(Optional.empty());

        OpeningReconciliationPreviewResponse preview = service.previewOpening(registerUuid, FundType.ACCOUNT, today);

        assertFalse(preview.hasPreviousClosing());
        assertEquals(0, preview.expectedOpeningBalance().compareTo(BigDecimal.ZERO));
    }

    @Test
    void mismatchWithoutReasonIsRejected() {
        mockPreviousClosing(new BigDecimal("3000.00"));
        assertThrows(ClientValidationException.class, () -> service.openSessionWithReconciliation(
                registerUuid,
                new ReconciledOpenSessionRequest(new BigDecimal("2500.00"), null, FundType.PETTY_CASH, today, null, null, null, null)
        ));
    }

    @Test
    void otherReasonRequiresDetailedExplanation() {
        mockPreviousClosing(new BigDecimal("3000.00"));
        assertThrows(ClientValidationException.class, () -> service.openSessionWithReconciliation(
                registerUuid,
                new ReconciledOpenSessionRequest(new BigDecimal("2500.00"), null, FundType.PETTY_CASH, today, "OTHER", "short", null, null)
        ));
    }

    @Test
    void duplicatePendingSubmissionThrowsConflict() {
        when(reconciliationRepository.findPendingForRegisterFundDate(1L, FundType.PETTY_CASH, today))
                .thenReturn(Optional.of(sampleRow("SHORTAGE", "PENDING_APPROVAL", new BigDecimal("3000.00"), new BigDecimal("2500.00"), new BigDecimal("-500.00"), null)));

        assertThrows(ResponseStatusException.class, () -> service.openSessionWithReconciliation(
                registerUuid,
                new ReconciledOpenSessionRequest(new BigDecimal("2500.00"), null, FundType.PETTY_CASH, today, "UNKNOWN", "Duplicate attempt", null, null)
        ));
    }

    @Test
    void managerApprovalOpensSessionAndMarksApproved() {
        CashOpeningReconciliationRepository.ReconciliationRow pending = sampleRow("SHORTAGE", "PENDING_APPROVAL", new BigDecimal("3000.00"), new BigDecimal("2500.00"), new BigDecimal("-500.00"), null);
        CashOpeningReconciliationRepository.ReconciliationRow approved = sampleRow("SHORTAGE", "APPROVED", new BigDecimal("3000.00"), new BigDecimal("2500.00"), new BigDecimal("-500.00"), 200L);

        when(reconciliationRepository.findByUuid(pending.uuid())).thenReturn(Optional.of(pending));
        mockOpenSession(new BigDecimal("2500.00"));
        when(reconciliationRepository.markApproved(eq(pending.id()), eq(99L), any(), any())).thenReturn(approved);

        CashOpeningReconciliationResponse res = service.approveReconciliation(pending.uuid());
        assertEquals("APPROVED", res.approvalStatus());
        assertNotNull(res.openedSessionUuid());
    }

    @Test
    void managerRejectionBlocksOpeningAndRecordsReason() {
        CashOpeningReconciliationRepository.ReconciliationRow pending = sampleRow("SHORTAGE", "PENDING_APPROVAL", new BigDecimal("3000.00"), new BigDecimal("2500.00"), new BigDecimal("-500.00"), null);
        CashOpeningReconciliationRepository.ReconciliationRow rejected = sampleRow("SHORTAGE", "REJECTED", new BigDecimal("3000.00"), new BigDecimal("2500.00"), new BigDecimal("-500.00"), null);

        when(reconciliationRepository.findByUuid(pending.uuid())).thenReturn(Optional.of(pending));
        when(reconciliationRepository.markRejected(eq(pending.id()), any(), any(), eq("Recount drawer"))).thenReturn(rejected);

        CashOpeningReconciliationResponse res = service.rejectReconciliation(pending.uuid(), new RejectOpeningReconciliationRequest("Recount drawer"));
        assertEquals("REJECTED", res.approvalStatus());
        verify(cashRegisterRepository, never()).openSession(any(), any(), any(), any(), any());
    }

    private void mockPreviousClosing(BigDecimal closing) {
        when(reconciliationRepository.findLatestClosedSession(eq(1L), eq(FundType.PETTY_CASH), any()))
                .thenReturn(Optional.of(new CashOpeningReconciliationRepository.ClosedSessionSummary(50L, UUID.randomUUID(), OffsetDateTime.now().minusDays(1), closing)));
    }

    private void mockOpenSession(BigDecimal opening) {
        when(cashRegisterRepository.openSession(any(), eq(1L), any(), eq(opening), eq(FundType.PETTY_CASH)))
                .thenReturn(new CashRegisterSession(
                        99L, UUID.randomUUID(), 1L, "Main Billing Counter", 10L,
                        OffsetDateTime.now(), opening, null, null, null, null, null,
                        CashSessionStatus.OPEN
                ));
    }

    private void mockCreateReconciliation(String varianceType, String approvalStatus, BigDecimal expected, BigDecimal actual, BigDecimal diff, Long openedSessionId) {
        when(reconciliationRepository.create(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any()
        )).thenReturn(sampleRow(varianceType, approvalStatus, expected, actual, diff, openedSessionId));
    }

    private CashOpeningReconciliationRepository.ReconciliationRow sampleRow(
            String varianceType, String approvalStatus, BigDecimal expected, BigDecimal actual, BigDecimal diff, Long openedSessionId
    ) {
        return new CashOpeningReconciliationRepository.ReconciliationRow(
                500L, UUID.randomUUID(), 1L, registerUuid, "Main Billing Counter", FundType.PETTY_CASH, today,
                50L, UUID.randomUUID(), openedSessionId, openedSessionId != null ? UUID.randomUUID() : null,
                expected, actual, diff, varianceType, "HANDOVER_DISCREPANCY", "Sample explanation",
                approvalStatus, new BigDecimal("100.00"), null, 10L, "cashier1", Instant.now(),
                null, null, null, null, null, null
        );
    }
}
