
package com.autoparts.erp.dailyclosing.serviceimpl;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.AuthenticatedUser;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.common.util.PaginationUtils;
import com.autoparts.erp.dailyclosing.dto.DailyClosingResponse;
import com.autoparts.erp.dailyclosing.repository.DailyClosingRepository;
import com.autoparts.erp.dailyclosing.service.DailyClosingService;

@Service
@Transactional(readOnly = true)
public class DailyClosingServiceImpl
        implements DailyClosingService {

    private final DailyClosingRepository repository;
    private final CurrentUserService currentUserService;
    private final AuditLogService auditLogService;
    private final ZoneId businessZone;

    public DailyClosingServiceImpl(
            DailyClosingRepository repository,
            CurrentUserService currentUserService,
            AuditLogService auditLogService,
            @Value("${app.business.time-zone:Asia/Kolkata}")
            String businessTimeZone
    ) {
        this.repository = repository;
        this.currentUserService = currentUserService;
        this.auditLogService = auditLogService;
        this.businessZone = ZoneId.of(businessTimeZone);
    }

    // ---------------------------------------------------------
    // CLOSE BUSINESS DATE
    // ADMIN / MANAGER ONLY
    // ---------------------------------------------------------

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("DAILY_CLOSING.PERFORM")
    public DailyClosingResponse closeBusinessDate(
            LocalDate businessDate,
            String notes
    ) {
        return closeBusinessDate(businessDate, notes, null, null);
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("DAILY_CLOSING.PERFORM")
    public DailyClosingResponse closeBusinessDate(
            LocalDate businessDate,
            String notes,
            java.math.BigDecimal accountActualBalance,
            String accountReconciliationNotes
    ) {

        if (businessDate == null) {
            throw badRequest("Business date is required");
        }

        LocalDate today = LocalDate.now(businessZone);

        if (businessDate.isAfter(today)) {
            throw badRequest(
                    "Future business dates cannot be closed"
            );
        }

        if (repository.existsByBusinessDate(businessDate)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Daily closing already exists for this date"
            );
        }

        // Calculate business-day boundaries using configured timezone.
        OffsetDateTime start = businessDate
                .atStartOfDay(businessZone)
                .toOffsetDateTime();

        OffsetDateTime end = businessDate
                .plusDays(1)
                .atStartOfDay(businessZone)
                .toOffsetDateTime();

        // Ensure all cash-register sessions are closed first.
        if (repository.hasOpenSessions(start, end)) {
            throw badRequest(
                    "Close all cash register sessions opened on this date first"
            );
        }

        Long userId = currentUserService.getCurrentUserId();

        String cleanNotes =
                notes == null || notes.isBlank()
                        ? null
                        : notes.trim();

        String cleanAccountNotes =
                accountReconciliationNotes == null || accountReconciliationNotes.isBlank()
                        ? null
                        : accountReconciliationNotes.trim();

        try {

            // Create daily closing.
            DailyClosingResponse closing = (accountActualBalance == null && cleanAccountNotes == null)
                    ? repository.createClosing(
                            businessDate,
                            start,
                            end,
                            userId,
                            cleanNotes
                    )
                    : repository.createClosing(
                            businessDate,
                            start,
                            end,
                            userId,
                            cleanNotes,
                            accountActualBalance,
                            cleanAccountNotes
                    );

            // Prepare audit information.
            Map<String, Object> auditData = new HashMap<>();

            auditData.put(
                    "businessDate",
                    businessDate.toString()
            );

            auditData.put(
                    "startDateTime",
                    start.toString()
            );

            auditData.put(
                    "endDateTime",
                    end.toString()
            );

            auditData.put(
                    "closedByUserId",
                    userId
            );

            auditData.put(
                    "notes",
                    cleanNotes
            );

            // Record audit log.
            auditLogService.log(
                    "CREATE",
                    "DAILY_CLOSING",
                    businessDate.toString(),
                    "Daily business closing created",
                    null,
                    auditData
            );

            return closing;

        } catch (DuplicateKeyException ex) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Daily closing already exists for this date"
            );
        }
    }

    // ---------------------------------------------------------
    // FIND DAILY CLOSING BY BUSINESS DATE
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @AuthenticatedUser
    @RequiresPermission("DAILY_CLOSING.VIEW")
    public DailyClosingResponse findByBusinessDate(
            LocalDate businessDate
    ) {

        if (businessDate == null) {
            throw badRequest("Business date is required");
        }

        return repository.findByBusinessDate(businessDate)
                .orElseThrow(() ->
                        notFound(
                                "Daily closing not found for date: "
                                        + businessDate
                        )
                );
    }

    private com.autoparts.erp.dailyclosing.dto.DailyClosingSummary applyPreviewAccountValues(
                    com.autoparts.erp.dailyclosing.dto.DailyClosingSummary summary,
                    java.math.BigDecimal accountActualBalance,
                    java.math.BigDecimal accountDifference,
                    java.math.BigDecimal combinedActual,
                    java.math.BigDecimal combinedDifference
    ) {
                return new com.autoparts.erp.dailyclosing.dto.DailyClosingSummary(
                        summary.salesCount(),
                        summary.salesTotal(),
                        summary.salesPaidTotal(),
                        summary.salesBalanceTotal(),
                        summary.salesCashTotal(),
                        summary.salesUpiTotal(),
                        summary.salesCardTotal(),
                        summary.salesBankTotal(),
                        summary.salesCreditTotal(),
                        summary.salesReturnCount(),
                        summary.salesReturnTotal(),
                        summary.salesRefundTotal(),
                        summary.salesRefundCashTotal(),
                        summary.salesRefundUpiTotal(),
                        summary.salesRefundCardTotal(),
                        summary.salesRefundBankTotal(),
                        summary.salesRefundCreditTotal(),
                        summary.purchaseCount(),
                        summary.purchaseTotal(),
                        summary.purchaseCashTotal(),
                        summary.purchaseUpiTotal(),
                        summary.purchaseCardTotal(),
                        summary.purchaseBankTotal(),
                        summary.expenseCount(),
                        summary.expenseTotal(),
                        summary.expenseCashTotal(),
                        summary.expenseUpiTotal(),
                        summary.expenseCardTotal(),
                        summary.expenseBankTotal(),
                        summary.registerCount(),
                        summary.cashOpeningTotal(),
                        summary.cashInTotal(),
                        summary.cashOutTotal(),
                        summary.cashExpectedTotal(),
                        combinedActual,
                        combinedDifference,
                        summary.pettyCashOpeningTotal(),
                        summary.pettyCashInTotal(),
                        summary.pettyCashOutTotal(),
                        summary.pettyCashExpectedTotal(),
                        summary.pettyCashActualTotal(),
                        summary.pettyCashDifferenceTotal(),
                        summary.accountOpeningTotal(),
                        summary.accountInTotal(),
                        summary.accountOutTotal(),
                        summary.accountExpectedTotal(),
                        accountActualBalance,
                        accountDifference,
                        summary.fundTransferTotal()
                );
    }

    // ---------------------------------------------------------
    // FIND DAILY CLOSING BY UUID
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @AuthenticatedUser
    @RequiresPermission("DAILY_CLOSING.VIEW")
    public DailyClosingResponse findByUuid(UUID uuid) {

        if (uuid == null) {
            throw badRequest("Daily closing UUID is required");
        }

        return repository.findByUuid(uuid)
                .orElseThrow(() ->
                        notFound("Daily closing not found")
                );
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("DAILY_CLOSING.VIEW")
    public PageResponse<DailyClosingResponse> findPaged(
            int page,
            int size,
            LocalDate fromDate,
            LocalDate toDate,
            String sortBy,
            String sortDir
    ) {
        int safePage = Math.max(page, 0);
        int safeSize = (size <= 0) ? 20 : Math.min(size, 100);
        int offset = PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<DailyClosingResponse> content = repository.findPaged(
                offset, safeSize, fromDate, toDate, sortBy, sortDir
        );
        long total = repository.countPaged(fromDate, toDate);

        return PageResponse.of(content, safePage, safeSize, total);
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("DAILY_CLOSING.VIEW")
    public com.autoparts.erp.dailyclosing.dto.DailyClosingPreviewResponse previewBusinessDate(
            LocalDate businessDate
    ) {
        return previewBusinessDate(businessDate, null, null);
    }

    @Override
    @AuthenticatedUser
    @RequiresPermission("DAILY_CLOSING.VIEW")
    public com.autoparts.erp.dailyclosing.dto.DailyClosingPreviewResponse previewBusinessDate(
            LocalDate businessDate,
            java.math.BigDecimal accountActualBalance,
            String accountReconciliationNotes
    ) {
        if (businessDate == null) {
            throw badRequest("Business date is required");
        }

        LocalDate today = LocalDate.now(businessZone);
        List<String> errors = new java.util.ArrayList<>();

        if (businessDate.isAfter(today)) {
            errors.add("Future business dates cannot be closed.");
        }

        boolean alreadyClosed = repository.existsByBusinessDate(businessDate);

        OffsetDateTime start = businessDate.atStartOfDay(businessZone).toOffsetDateTime();
        OffsetDateTime end = businessDate.plusDays(1).atStartOfDay(businessZone).toOffsetDateTime();

        if (alreadyClosed) {
            DailyClosingResponse savedClosing = repository.findByBusinessDate(businessDate)
                    .orElseThrow(() -> notFound("Daily closing not found for date: " + businessDate));
            errors.add("Daily closing already exists for " + businessDate + ".");
            return new com.autoparts.erp.dailyclosing.dto.DailyClosingPreviewResponse(
                    businessDate,
                    true,
                    false,
                    false,
                    0,
                    false,
                    false,
                    savedClosing.summary(),
                    savedClosing.cashRegisters(),
                    errors,
                    savedClosing
            );
        }

        long openSessionCount = repository.countOpenSessions(end);
        long openPettyCashCount = repository.countOpenSessionsByFund(end, FundType.PETTY_CASH);
        long openAccountCount = repository.countOpenSessionsByFund(end, FundType.ACCOUNT);
        boolean hasOpenPettyCashSession = openPettyCashCount > 0;
        boolean hasOpenAccountSession = openAccountCount > 0;
        boolean hasOpenSessions = openSessionCount > 0;
        if (hasOpenPettyCashSession) {
            errors.add("Open Petty Cash session must be closed before daily closing.");
        }
        if (hasOpenAccountSession) {
            errors.add("Open Account session must be closed before daily closing.");
        }
        if (hasOpenSessions && !hasOpenPettyCashSession && !hasOpenAccountSession) {
            errors.add(openSessionCount + " open cash register session(s) must be closed before daily closing.");
        }

        var summary = repository.previewSummary(businessDate, start, end);
        if (accountActualBalance != null) {
            java.math.BigDecimal accountDifference = accountActualBalance.subtract(summary.accountExpectedTotal());
            java.math.BigDecimal combinedActual = summary.pettyCashActualTotal().add(accountActualBalance);
            java.math.BigDecimal combinedDifference = summary.pettyCashDifferenceTotal().add(accountDifference);
            summary = applyPreviewAccountValues(
                    summary,
                    accountActualBalance,
                    accountDifference,
                    combinedActual,
                    combinedDifference
            );
        }
        var cashRegisters = repository.previewRegisterClosings(start, end);
        boolean canClose = errors.isEmpty();

        return new com.autoparts.erp.dailyclosing.dto.DailyClosingPreviewResponse(
                businessDate,
                alreadyClosed,
                canClose,
                hasOpenSessions,
                openSessionCount,
                hasOpenPettyCashSession,
                hasOpenAccountSession,
                summary,
                cashRegisters,
                errors,
                null
        );
    }

    // ---------------------------------------------------------
    // BAD REQUEST EXCEPTION
    // ---------------------------------------------------------

    private ResponseStatusException badRequest(String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    // ---------------------------------------------------------
    // NOT FOUND EXCEPTION
    // ---------------------------------------------------------

    private ResponseStatusException notFound(String message) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                message
        );
    }
}
