package com.autoparts.erp.inventory.controller;

import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.inventory.dto.BatchStockAdjustmentRequest;
import com.autoparts.erp.inventory.dto.BatchStockOperationResponse;
import com.autoparts.erp.inventory.dto.BatchStockReconciliationRequest;
import com.autoparts.erp.inventory.dto.ProductBatchReconciliationRequest;
import com.autoparts.erp.inventory.dto.ProductMrpBatchesResponse;
import com.autoparts.erp.inventory.service.MrpBatchService;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchResponse;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory/mrp-batches")
public class MrpBatchController {

    public record CreateMrpBatchRequest(
            @NotNull UUID productUuid,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 10, fraction = 2)
            BigDecimal mrp,
            @NotNull @DecimalMin(value = "0.00") @Digits(integer = 10, fraction = 2)
            BigDecimal purchaseRate,
            @DecimalMin(value = "0.00") @Digits(integer = 4, fraction = 2)
            BigDecimal salesPercentage,
            @NotNull @DecimalMin(value = "0.001") @Digits(integer = 9, fraction = 3)
            BigDecimal qtyReceived,
            String supplierName,
            LocalDate purchaseDate
    ) {}

    public record UpdateBatchStatusRequest(@NotBlank String status) {}

    public record UpdateBatchDetailsRequest(
            @NotNull(message = "Purchase rate is required")
            @DecimalMin(value = "0.00", message = "Purchase rate cannot be negative")
            @Digits(integer = 10, fraction = 2, message = "Purchase rate supports up to 2 decimal places")
            BigDecimal purchaseRate,
            @NotNull(message = "MRP is required")
            @DecimalMin(value = "0.01", message = "MRP must be greater than zero")
            @Digits(integer = 10, fraction = 2, message = "MRP supports up to 2 decimal places")
            BigDecimal mrp,
            @DecimalMin(value = "0.000", message = "Received quantity cannot be negative")
            @Digits(integer = 9, fraction = 3, message = "Received quantity supports up to 3 decimal places")
            BigDecimal qtyReceived
    ) {}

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

    @RequiresPermission("INVENTORY.VIEW")
    @GetMapping("/product/{productUuid}")
    public ProductMrpBatchesResponse getProductBatches(@PathVariable UUID productUuid) {
        return mrpBatchService.getProductBatches(productUuid);
    }

    @AdminOrManager
    @RequiresPermission("INVENTORY.ADJUST")
    @PostMapping("/{batchUuid}/adjustments")
    public BatchStockOperationResponse adjustBatchStock(
            @PathVariable UUID batchUuid,
            @Valid @RequestBody BatchStockAdjustmentRequest req
    ) {
        return mrpBatchService.adjustBatchStock(batchUuid, req);
    }

    @AdminOrManager
    @RequiresPermission("INVENTORY.RECONCILE")
    @PostMapping("/{batchUuid}/reconcile")
    public BatchStockOperationResponse reconcileBatchStock(
            @PathVariable UUID batchUuid,
            @Valid @RequestBody BatchStockReconciliationRequest req
    ) {
        return mrpBatchService.reconcileBatchStock(batchUuid, req);
    }

    @AdminOrManager
    @RequiresPermission("INVENTORY.RECONCILE")
    @PostMapping("/product/{productUuid}/reconcile")
    public ProductMrpBatchesResponse reconcileProductBatches(
            @PathVariable UUID productUuid,
            @Valid @RequestBody ProductBatchReconciliationRequest req
    ) {
        return mrpBatchService.reconcileProductBatches(productUuid, req);
    }

    @RequiresPermission("INVENTORY.ADJUST")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MrpBatchResponse createBatch(@Valid @RequestBody CreateMrpBatchRequest req) {
        try {
            return mrpBatchService.createManualBatch(
                    req.productUuid(),
                    req.mrp(),
                    req.purchaseRate(),
                    req.salesPercentage(),
                    req.qtyReceived(),
                    req.supplierName(),
                    req.purchaseDate()
            );
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @AdminOrManager
    @RequiresPermission("INVENTORY.ADJUST")
    @PatchMapping("/{uuid}")
    public MrpBatchResponse updateBatchDetails(
            @PathVariable UUID uuid,
            @Valid @RequestBody UpdateBatchDetailsRequest req
    ) {
        try {
            return mrpBatchService.updateBatchDetails(uuid, req.purchaseRate(), req.mrp(), req.qtyReceived());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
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
