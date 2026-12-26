package com.autoparts.erp.cashregister.controller;

import com.autoparts.erp.auth.security.annotation.AdminOnly;
import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.auth.security.annotation.SalesAccess;
import com.autoparts.erp.cashregister.dto.*;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.service.CashOpeningReconciliationService;
import com.autoparts.erp.cashregister.service.CashRegisterService;
import com.autoparts.erp.common.annotation.DeprecatedUnpagedEndpoint;
import com.autoparts.erp.common.dto.PageResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cash-registers")
public class CashRegisterController {

    private final CashRegisterService cashRegisterService;
    private final CashOpeningReconciliationService reconciliationService;

    public CashRegisterController(
        CashRegisterService cashRegisterService,
        CashOpeningReconciliationService reconciliationService
    ) {
        this.cashRegisterService = cashRegisterService;
        this.reconciliationService = reconciliationService;
    }

    @AdminOrManager
    @RequiresPermission("CASH_REGISTER.CREATE")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CashRegisterResponse createRegister(
        @Valid @RequestBody CreateCashRegisterRequest request
    ) {
        return cashRegisterService.createRegister(request);
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping
    public List<CashRegisterResponse> findAllRegisters() {
        return cashRegisterService.findAllRegisters();
    }

    @SalesAccess
    @RequiresPermission("CASH_REGISTER.OPEN")
    @PostMapping("/{registerUuid}/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public CashSessionResponse openSession(
        @PathVariable UUID registerUuid,
        @Valid @RequestBody OpenCashSessionRequest request
    ) {
        return cashRegisterService.openSession(registerUuid, request);
    }

    @SalesAccess
    @RequiresPermission("CASH_REGISTER.CLOSE")
    @PostMapping("/sessions/{sessionUuid}/close")
    public CashSessionResponse closeSession(
        @PathVariable UUID sessionUuid,
        @Valid @RequestBody CloseCashSessionRequest request
    ) {
        return cashRegisterService.closeSession(sessionUuid, request);
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/{registerUuid}/sessions/latest")
    public ResponseEntity<CashSessionResponse> findLatestSession(
        @PathVariable UUID registerUuid,
        @RequestParam(required = false) FundType fundType
    ) {
        return (fundType != null
                ? cashRegisterService.findLatestSession(registerUuid, fundType)
                : cashRegisterService.findLatestSession(registerUuid))
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @RequiresPermission("CASH_REGISTER.OPEN")
    @PostMapping("/sessions/{sessionUuid}/movements")
    @ResponseStatus(HttpStatus.CREATED)
    public CashMovementResponse createMovement(
        @PathVariable UUID sessionUuid,
        @Valid @RequestBody CreateCashMovementRequest request
    ) {
        return cashRegisterService.createMovement(sessionUuid, request);
    }

    @Deprecated(since = "2.0")
    @DeprecatedUnpagedEndpoint(limit = 500, pagedUrl = "/api/v1/cash-registers/sessions/{sessionUuid}/movements/paged", deprecationDate = "2026-11-22T00:00:00Z")
    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/sessions/{sessionUuid}/movements")
    public List<CashMovementResponse> findMovements(
        @PathVariable UUID sessionUuid
    ) {
        return cashRegisterService.findMovements(sessionUuid);
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/movements/paged")
    public ResponseEntity<PageResponse<CashMovementResponse>> findAllMovementsPaged(
            @RequestParam(required = false) UUID sessionUuid,
            @RequestParam(required = false) FundType fundType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String movementType,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String referenceNumber,
            @RequestParam(required = false) String reversalStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(cashRegisterService.findAllMovementsPaged(
            sessionUuid, fundType, fromDate, toDate, movementType, categoryId, referenceNumber, reversalStatus, page, size, sortBy, sortDir
        ));
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/sessions/{sessionUuid}/movements/paged")
    public ResponseEntity<PageResponse<CashMovementResponse>> findMovementsPaged(
            @PathVariable UUID sessionUuid,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(cashRegisterService.findMovementsPaged(sessionUuid, fromDate, toDate, page, size, sortBy, sortDir));
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/sessions/paged")
    public ResponseEntity<PageResponse<CashSessionResponse>> findSessionsPaged(
            @RequestParam(required = false) UUID registerUuid,
            @RequestParam(required = false) FundType fundType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(
            cashRegisterService.findSessionsPaged(registerUuid, fundType, status, fromDate, toDate, page, size)
        );
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/sessions/active/me")
    public ResponseEntity<CashSessionResponse> findMyActiveSession() {
        return cashRegisterService.findMyActiveSession()
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/sessions/active")
    public List<CashSessionResponse> findActiveSessions() {
        return cashRegisterService.findActiveSessions();
    }

    @AdminOrManager
    @RequiresPermission("CASH_REGISTER.OPEN")
    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public FundTransferResponse transferFunds(
        @Valid @RequestBody FundTransferRequest request
    ) {
        return cashRegisterService.transferFunds(request);
    }

    // --- Next-Day Cash Opening Reconciliation & Approval ---

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/{registerUuid}/opening-preview")
    public ResponseEntity<OpeningReconciliationPreviewResponse> previewOpening(
            @PathVariable UUID registerUuid,
            @RequestParam(required = false) FundType fundType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate
    ) {
        return ResponseEntity.ok(reconciliationService.previewOpening(registerUuid, fundType, businessDate));
    }

    @RequiresPermission("CASH_REGISTER.OPEN")
    @PostMapping("/{registerUuid}/sessions/reconciled")
    public ResponseEntity<ReconciledOpenSessionResponse> openSessionWithReconciliation(
            @PathVariable UUID registerUuid,
            @Valid @RequestBody ReconciledOpenSessionRequest request
    ) {
        ReconciledOpenSessionResponse response = reconciliationService.openSessionWithReconciliation(registerUuid, request);
        HttpStatus status = response.opened() ? HttpStatus.CREATED : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(response);
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/opening-reconciliations")
    public ResponseEntity<PageResponse<CashOpeningReconciliationResponse>> listOpeningReconciliations(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) FundType fundType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(reconciliationService.listReconciliations(status, fundType, page, size));
    }

    @AdminOrManager
    @RequiresPermission("CASH_REGISTER.APPROVE_VARIANCE")
    @PostMapping("/opening-reconciliations/{reconciliationUuid}/approve")
    public ResponseEntity<CashOpeningReconciliationResponse> approveOpeningReconciliation(
            @PathVariable UUID reconciliationUuid
    ) {
        return ResponseEntity.ok(reconciliationService.approveReconciliation(reconciliationUuid));
    }

    @AdminOrManager
    @RequiresPermission("CASH_REGISTER.APPROVE_VARIANCE")
    @PostMapping("/opening-reconciliations/{reconciliationUuid}/reject")
    public ResponseEntity<CashOpeningReconciliationResponse> rejectOpeningReconciliation(
            @PathVariable UUID reconciliationUuid,
            @Valid @RequestBody RejectOpeningReconciliationRequest request
    ) {
        return ResponseEntity.ok(reconciliationService.rejectReconciliation(reconciliationUuid, request));
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/reconciliation-settings")
    public ResponseEntity<CashReconciliationSettingsDto> getReconciliationSettings() {
        return ResponseEntity.ok(reconciliationService.getSettings());
    }

    @AdminOnly
    @RequiresPermission("SETTINGS.CASH_RECONCILIATION.UPDATE")
    @PutMapping("/reconciliation-settings")
    public ResponseEntity<CashReconciliationSettingsDto> updateReconciliationSettings(
            @Valid @RequestBody CashReconciliationSettingsDto request
    ) {
        return ResponseEntity.ok(reconciliationService.updateSettings(request));
    }
}