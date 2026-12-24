package com.autoparts.erp.finance.debt.controller;

import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.CreateDebtRequest;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtSummary;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.UpdateDebtRequest;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.UpdateStatusRequest;
import com.autoparts.erp.finance.debt.service.PersonalDebtService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/finance/debts")
public class PersonalDebtController {

    private final PersonalDebtService service;

    public PersonalDebtController(PersonalDebtService service) {
        this.service = service;
    }

    @RequiresPermission("EXPENSES.VIEW")
    @GetMapping("/paged")
    public PageResponse<DebtResponse> listPaged(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.listPaged(status, search, page, size);
    }

    @RequiresPermission("EXPENSES.VIEW")
    @GetMapping("/summary")
    public DebtSummary summary() {
        return service.getSummary();
    }

    @AdminOrManager
    @RequiresPermission("EXPENSES.CREATE")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DebtResponse create(@Valid @RequestBody CreateDebtRequest req, Authentication auth) {
        String actor = auth != null ? auth.getName() : "system";
        try {
            return service.create(req, actor);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @AdminOrManager
    @RequiresPermission("EXPENSES.CREATE")
    @PutMapping("/{uuid}")
    public DebtResponse update(
            @PathVariable UUID uuid,
            @Valid @RequestBody UpdateDebtRequest req
    ) {
        try {
            return service.update(uuid, req);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @AdminOrManager
    @RequiresPermission("EXPENSES.CREATE")
    @PatchMapping("/{uuid}/status")
    public DebtResponse updateStatus(
            @PathVariable UUID uuid,
            @Valid @RequestBody UpdateStatusRequest req
    ) {
        try {
            return service.updateStatus(uuid, req.status(), req.receivedAt());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @AdminOrManager
    @RequiresPermission("EXPENSES.CREATE")
    @DeleteMapping("/{uuid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID uuid) {
        if (!service.delete(uuid)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Debt record not found.");
        }
    }
}
