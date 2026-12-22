package com.autoparts.erp.inventory.controller;

import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.inventory.service.MrpBatchService;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchResponse;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory/mrp-batches")
public class MrpBatchController {

    public record UpdateBatchStatusRequest(@NotBlank String status) {}

    private final MrpBatchService mrpBatchService;

    public MrpBatchController(MrpBatchService mrpBatchService) {
        this.mrpBatchService = mrpBatchService;
    }

    @RequiresPermission("INVENTORY.VIEW")
    @GetMapping("/paged")
    public PageResponse<MrpBatchResponse> listPaged(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return mrpBatchService.listPaged(status, search, page, size);
    }

    @RequiresPermission("INVENTORY.VIEW")
    @GetMapping("/summary")
    public MrpBatchSummary summary() {
        return mrpBatchService.getSummary();
    }

    @RequiresPermission("INVENTORY.ADJUST")
    @PatchMapping("/{uuid}/status")
    public MrpBatchResponse updateStatus(
            @PathVariable UUID uuid,
            @Valid @RequestBody UpdateBatchStatusRequest req
    ) {
        try {
            return mrpBatchService.updateStatus(uuid, req.status());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }
}
