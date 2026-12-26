
package com.autoparts.erp.dailyclosing.controller;

import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.common.dto.PageResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.autoparts.erp.dailyclosing.dto.DailyClosingResponse;
import com.autoparts.erp.dailyclosing.dto.DailyClosingTransactionDto;
import com.autoparts.erp.dailyclosing.service.DailyClosingService;
import com.autoparts.erp.dailyclosing.service.DailyClosingTransactionsService;
import java.util.List;

import jakarta.validation.constraints.Size;

import com.autoparts.erp.dailyclosing.dto.DailyClosingPreviewResponse;
@RestController
@RequestMapping("/api/v1/daily-closings")
public class DailyClosingController {

    private final DailyClosingService service;
    private final DailyClosingTransactionsService transactionsService;

    public DailyClosingController(
        DailyClosingService service,
        DailyClosingTransactionsService transactionsService
    ) {
        this.service = service;
        this.transactionsService = transactionsService;
    }

    @AdminOrManager
    @RequiresPermission("DAILY_CLOSING.PERFORM")
    @PostMapping
    public ResponseEntity<DailyClosingResponse> closeBusinessDate(

        @RequestParam
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate businessDate,

        @RequestParam(required = false)
        @Size(max = 1000)
        String notes,

        @RequestParam(required = false)
        BigDecimal accountActualBalance,

        @RequestParam(required = false)
        @Size(max = 1000)
        String accountReconciliationNotes

    ) {

        DailyClosingResponse response =
            service.closeBusinessDate(businessDate, notes, accountActualBalance, accountReconciliationNotes);

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    @RequiresPermission("DAILY_CLOSING.VIEW")
    @GetMapping("/preview")
    public ResponseEntity<DailyClosingPreviewResponse> previewBusinessDate(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate,
            @RequestParam(required = false) BigDecimal accountActualBalance,
            @RequestParam(required = false) @Size(max = 1000) String accountReconciliationNotes
    ) {
        return ResponseEntity.ok(
            service.previewBusinessDate(
                businessDate,
                accountActualBalance,
                accountReconciliationNotes
            )
        );
    }

    @RequiresPermission("DAILY_CLOSING.VIEW")
    @GetMapping("/date/{businessDate}")
    public ResponseEntity<DailyClosingResponse> findByBusinessDate(

        @PathVariable
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate businessDate

    ) {

        return ResponseEntity.ok(
            service.findByBusinessDate(businessDate)
        );
    }

    @RequiresPermission("DAILY_CLOSING.VIEW")
    @GetMapping("/{uuid}")
    public ResponseEntity<DailyClosingResponse> findByUuid(
        @PathVariable UUID uuid
    ) {

        return ResponseEntity.ok(
            service.findByUuid(uuid)
        );
    }

    @RequiresPermission("DAILY_CLOSING.VIEW")
    @GetMapping("/transactions")
    public ResponseEntity<List<DailyClosingTransactionDto>> findTransactions(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate
    ) {
        return ResponseEntity.ok(transactionsService.findTransactionsForBusinessDate(businessDate));
    }

    @RequiresPermission("DAILY_CLOSING.VIEW")
    @GetMapping("/paged")
    public ResponseEntity<PageResponse<DailyClosingResponse>> findPaged(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "businessDate") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(
                service.findPaged(page, size, fromDate, toDate, sortBy, sortDir)
        );
    }
}
