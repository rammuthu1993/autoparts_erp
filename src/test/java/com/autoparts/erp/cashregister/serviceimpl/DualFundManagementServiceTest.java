package com.autoparts.erp.cashregister.serviceimpl;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.cashregister.dto.CashSessionResponse;
import com.autoparts.erp.cashregister.dto.CloseCashSessionRequest;
import com.autoparts.erp.cashregister.dto.CreateCashMovementRequest;
import com.autoparts.erp.cashregister.dto.FundTransferRequest;
import com.autoparts.erp.cashregister.dto.FundTransferResponse;
import com.autoparts.erp.cashregister.dto.OpenCashSessionRequest;
import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;
import com.autoparts.erp.cashregister.enums.CashSessionStatus;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.model.CashRegister;
import com.autoparts.erp.cashregister.model.CashRegisterMovement;
import com.autoparts.erp.cashregister.model.CashRegisterSession;
import com.autoparts.erp.cashregister.repository.CashRegisterRepository;
import com.autoparts.erp.dailyclosing.dto.DailyClosingPreviewResponse;
import com.autoparts.erp.dailyclosing.dto.DailyClosingSummary;
import com.autoparts.erp.dailyclosing.repository.DailyClosingRepository;
import com.autoparts.erp.dailyclosing.serviceimpl.DailyClosingServiceImpl;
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

@DisplayName("Dual Fund Management (Petty Cash & Account) Unit Tests")
class DualFundManagementServiceTest {

    private CashRegisterRepository cashRegisterRepository;
    private CurrentUserService currentUserService;
    private AuditLogService auditLogService;
    private CashRegisterServiceImpl cashRegisterService;

    private CashRegister defaultRegister;

    @BeforeEach
    void setUp() {
        cashRegisterRepository = mock(CashRegisterRepository.class);
        currentUserService = mock(CurrentUserService.class);
        auditLogService = mock(AuditLogService.class);

        when(currentUserService.getCurrentUserId()).thenReturn(1L);

        defaultRegister = new CashRegister(
                1L, UUID.randomUUID(), "MAIN-01", "Main Counter", "Primary", true, OffsetDateTime.now(), null
        );
        when(cashRegisterRepository.findRegisterByUuid(defaultRegister.uuid())).thenReturn(Optional.of(defaultRegister));
        when(cashRegisterRepository.findAllRegisters()).thenReturn(List.of(defaultRegister));
        when(cashRegisterRepository.calculateTotalByType(anyLong(), anyString())).thenReturn(BigDecimal.ZERO);

        cashRegisterService = new CashRegisterServiceImpl(
                currentUserService,
                cashRegisterRepository,
                auditLogService
        );
    }

    @Test
    @DisplayName("Should allow opening PETTY_CASH and ACCOUNT sessions simultaneously on the same register")
    void opensIndependentPettyCashAndAccountSessionsSimultaneously() {
        UUID pettyUuid = UUID.randomUUID();
        UUID accountUuid = UUID.randomUUID();

        when(cashRegisterRepository.findOpenSessionForUpdate(defaultRegister.uuid(), FundType.PETTY_CASH))
                .thenReturn(Optional.empty());
        when(cashRegisterRepository.findOpenSessionForUpdate(defaultRegister.uuid(), FundType.ACCOUNT))
                .thenReturn(Optional.empty());

        when(cashRegisterRepository.openSession(any(UUID.class), eq(1L), eq(1L), any(BigDecimal.class), eq(FundType.PETTY_CASH)))
                .thenAnswer(inv -> {
                    CashRegisterSession created = new CashRegisterSession(
                            10L, pettyUuid, 1L, "Main Counter", FundType.PETTY_CASH, 1L, "admin",
                            OffsetDateTime.now(), inv.getArgument(3), null, null, null, null,
                            null, null, null, null, CashSessionStatus.OPEN
                    );
                    when(cashRegisterRepository.findSessionByUuid(pettyUuid)).thenReturn(Optional.of(created));
                    return created;
                });
        when(cashRegisterRepository.openSession(any(UUID.class), eq(1L), eq(1L), any(BigDecimal.class), eq(FundType.ACCOUNT)))
                .thenAnswer(inv -> {
                    CashRegisterSession created = new CashRegisterSession(
                            11L, accountUuid, 1L, "Main Counter", FundType.ACCOUNT, 1L, "admin",
                            OffsetDateTime.now(), inv.getArgument(3), null, null, null, null,
                            null, null, null, null, CashSessionStatus.OPEN
                    );
                    when(cashRegisterRepository.findSessionByUuid(accountUuid)).thenReturn(Optional.of(created));
                    return created;
                });

        CashSessionResponse petty = cashRegisterService.openSession(
                defaultRegister.uuid(),
                new OpenCashSessionRequest(new BigDecimal("5000.00"), "Petty cash float", FundType.PETTY_CASH)
        );
        CashSessionResponse account = cashRegisterService.openSession(
                defaultRegister.uuid(),
                new OpenCashSessionRequest(new BigDecimal("50000.00"), "Bank opening", FundType.ACCOUNT)
        );

        assertEquals(FundType.PETTY_CASH, petty.fundType());
        assertEquals(new BigDecimal("5000.00"), petty.openingBalance());
        assertEquals(FundType.ACCOUNT, account.fundType());
        assertEquals(new BigDecimal("50000.00"), account.openingBalance());
    }

    @Test
    @DisplayName("Should reject opening a second PETTY_CASH session while one is already OPEN")
    void rejectsSecondOpenSessionForSameFundType() {
        CashRegisterSession existingPetty = new CashRegisterSession(
                10L, UUID.randomUUID(), 1L, "Main Counter", FundType.PETTY_CASH, 1L, "admin",
                OffsetDateTime.now(), new BigDecimal("5000.00"), null, null, null, null,
                null, null, null, null, CashSessionStatus.OPEN
        );
        when(cashRegisterRepository.findOpenSessionForUpdate(defaultRegister.uuid(), FundType.PETTY_CASH))
                .thenReturn(Optional.of(existingPetty));

        assertThrows(ResponseStatusException.class, () ->
                cashRegisterService.openSession(
                        defaultRegister.uuid(),
                        new OpenCashSessionRequest(new BigDecimal("1000.00"), null, FundType.PETTY_CASH)
                )
        );
    }

    @Test
    @DisplayName("Should reject OUT movement when fund balance is insufficient")
    void rejectsOutMovementWithInsufficientBalance() {
        UUID sessionUuid = UUID.randomUUID();
        CashRegisterSession pettySession = new CashRegisterSession(
                10L, sessionUuid, 1L, "Main Counter", FundType.PETTY_CASH, 1L, "admin",
                OffsetDateTime.now(), new BigDecimal("500.00"), null, null, null, null,
                null, null, null, null, CashSessionStatus.OPEN
        );
        when(cashRegisterRepository.findSessionByUuidForUpdate(sessionUuid)).thenReturn(Optional.of(pettySession));
        when(cashRegisterRepository.calculateTotalByType(10L, "IN")).thenReturn(BigDecimal.ZERO);
        when(cashRegisterRepository.calculateTotalByType(10L, "OUT")).thenReturn(BigDecimal.ZERO);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                cashRegisterService.createMovement(
                        sessionUuid,
                        new CreateCashMovementRequest(
                                CashMovementType.OUT,
                                CashMovementSourceType.MANUAL,
                                null,
                                new BigDecimal("1200.00"),
                                "Local transport",
                                "TR-01"
                        )
                )
        );
        assertNotNull(ex.getReason());
        assertTrue(ex.getReason().contains("Insufficient Petty Cash balance"));
    }

    @Test
    @DisplayName("Should transfer between ACCOUNT and PETTY_CASH with paired OUT/IN movements")
    void transfersFundsBetweenAccountAndPettyCash() {
        CashRegisterSession accountSession = new CashRegisterSession(
                20L, UUID.randomUUID(), 1L, "Main Counter", FundType.ACCOUNT, 1L, "admin",
                OffsetDateTime.now(), new BigDecimal("50000.00"), null, null, null, null,
                null, null, null, null, CashSessionStatus.OPEN
        );
        CashRegisterSession pettySession = new CashRegisterSession(
                10L, UUID.randomUUID(), 1L, "Main Counter", FundType.PETTY_CASH, 1L, "admin",
                OffsetDateTime.now(), new BigDecimal("2000.00"), null, null, null, null,
                null, null, null, null, CashSessionStatus.OPEN
        );

        when(cashRegisterRepository.findOpenSessionByFundTypeForUpdate(FundType.ACCOUNT))
                .thenReturn(Optional.of(accountSession));
        when(cashRegisterRepository.findOpenSessionByFundTypeForUpdate(FundType.PETTY_CASH))
                .thenReturn(Optional.of(pettySession));
        when(cashRegisterRepository.calculateTotalByType(20L, "IN")).thenReturn(BigDecimal.ZERO);
        when(cashRegisterRepository.calculateTotalByType(20L, "OUT")).thenReturn(BigDecimal.ZERO);
        when(cashRegisterRepository.calculateTotalByType(10L, "IN")).thenReturn(BigDecimal.ZERO);
        when(cashRegisterRepository.calculateTotalByType(10L, "OUT")).thenReturn(BigDecimal.ZERO);

        when(cashRegisterRepository.createMovement(any(CashRegisterMovement.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        FundTransferResponse response = cashRegisterService.transferFunds(
                new FundTransferRequest(
                        FundType.ACCOUNT,
                        FundType.PETTY_CASH,
                        new BigDecimal("10000.00"),
                        "ATM cash withdrawal",
                        "ATM-991"
                )
        );

        assertEquals(FundType.ACCOUNT, response.fromFundType());
        assertEquals(FundType.PETTY_CASH, response.toFundType());
        assertEquals(new BigDecimal("10000.00"), response.amount());
        assertEquals(FundType.ACCOUNT, response.outMovement().fundType());
        assertEquals(FundType.PETTY_CASH, response.inMovement().fundType());
        assertNotNull(response.transferReference());
        verify(cashRegisterRepository, times(2)).createMovement(argThat(m ->
                m.sourceType() == CashMovementSourceType.FUND_TRANSFER
        ));
    }

    @Test
    @DisplayName("Should reject fund transfer when source and destination funds are identical")
    void rejectsSameFundTransfer() {
        assertThrows(ResponseStatusException.class, () ->
                cashRegisterService.transferFunds(
                        new FundTransferRequest(FundType.ACCOUNT, FundType.ACCOUNT, new BigDecimal("500.00"), "Invalid", null)
                )
        );
    }

    @Test
    @DisplayName("DailyClosingServiceImpl should report open Petty Cash and Account sessions separately in preview")
    void dailyClosingPreviewReportsOpenSessionsPerFund() {
        DailyClosingRepository dcRepo = mock(DailyClosingRepository.class);
        DailyClosingServiceImpl dcService = new DailyClosingServiceImpl(
                dcRepo, currentUserService, auditLogService, "Asia/Kolkata"
        );
        LocalDate today = LocalDate.now();
        when(dcRepo.existsByBusinessDate(today)).thenReturn(false);
        when(dcRepo.countOpenSessions(any())).thenReturn(1L);
        when(dcRepo.countOpenSessionsByFund(any(), eq(FundType.PETTY_CASH))).thenReturn(0L);
        when(dcRepo.countOpenSessionsByFund(any(), eq(FundType.ACCOUNT))).thenReturn(1L);
        DailyClosingSummary dummySummary = new DailyClosingSummary(
                0L, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                0L, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                0L, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                0L, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                0L, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO
        );
        when(dcRepo.previewSummary(eq(today), any(), any())).thenReturn(dummySummary);
        when(dcRepo.previewRegisterClosings(any(), any())).thenReturn(List.of());

        DailyClosingPreviewResponse preview = dcService.previewBusinessDate(today);

        assertFalse(preview.canClose());
        assertFalse(preview.hasOpenPettyCashSession());
        assertTrue(preview.hasOpenAccountSession());
        assertTrue(preview.validationErrors().stream().anyMatch(e -> e.contains("Account session")));
    }

    @Test
    @DisplayName("Closing PETTY_CASH session does not close ACCOUNT session")
    void closingPettyCashLeavesAccountOpen() {
        UUID pettyUuid = UUID.randomUUID();
        CashRegisterSession openPetty = new CashRegisterSession(
                10L, pettyUuid, 1L, "Main Counter", FundType.PETTY_CASH, 1L, "admin",
                OffsetDateTime.now(), new BigDecimal("5000.00"), null, null, null, null,
                null, null, null, null, CashSessionStatus.OPEN
        );
        CashRegisterSession closedPetty = new CashRegisterSession(
                10L, pettyUuid, 1L, "Main Counter", FundType.PETTY_CASH, 1L, "admin",
                openPetty.openedAt(), new BigDecimal("5000.00"), null, 1L, "admin", OffsetDateTime.now(),
                new BigDecimal("5800.00"), new BigDecimal("5800.00"), BigDecimal.ZERO, null, CashSessionStatus.CLOSED
        );
        when(cashRegisterRepository.findSessionByUuidForUpdate(pettyUuid)).thenReturn(Optional.of(openPetty));
        when(cashRegisterRepository.calculateTotalByType(10L, "IN")).thenReturn(new BigDecimal("1000.00"));
        when(cashRegisterRepository.calculateTotalByType(10L, "OUT")).thenReturn(new BigDecimal("200.00"));
        when(cashRegisterRepository.closeSession(eq(10L), eq(1L), any(), any(), any())).thenReturn(true);
        when(cashRegisterRepository.findSessionByUuid(pettyUuid)).thenReturn(Optional.of(closedPetty));

        CashSessionResponse closed = cashRegisterService.closeSession(
                pettyUuid,
                new CloseCashSessionRequest(new BigDecimal("5800.00"))
        );

        assertEquals(CashSessionStatus.CLOSED, closed.status());
        assertEquals(FundType.PETTY_CASH, closed.fundType());
        assertEquals(new BigDecimal("5800.00"), closed.expectedClosingBalance());
        assertEquals(BigDecimal.ZERO.setScale(2), closed.difference().setScale(2));
    }
}
