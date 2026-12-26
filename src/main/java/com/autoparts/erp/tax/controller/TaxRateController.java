package com.autoparts.erp.tax.controller;

import com.autoparts.erp.auth.security.annotation.AdminOnly;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.auth.security.annotation.SalesAccess;
import com.autoparts.erp.common.annotation.DeprecatedUnpagedEndpoint;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.common.exception.ApiException;
import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.settings.repository.AdminSettingsRepository;
import com.autoparts.erp.tax.dto.TaxRateCloseRequest;
import com.autoparts.erp.tax.dto.TaxRateCreateRequest;
import com.autoparts.erp.tax.dto.TaxRateResponse;
import com.autoparts.erp.tax.dto.TaxRateSupersedeRequest;
import com.autoparts.erp.tax.dto.TaxRateUpdateRequest;
import com.autoparts.erp.tax.dto.TaxSummaryResponse;
import com.autoparts.erp.tax.model.TaxErrorCode;
import com.autoparts.erp.tax.repository.TaxRateRepository;
import com.autoparts.erp.tax.service.TaxRateService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
@RestController
@RequestMapping("/api/v1/tax-rates")
public class TaxRateController {

    private final TaxRateService taxRateService;
    private final AdminSettingsRepository adminSettingsRepository;
    private final TaxRateRepository taxRateRepository;
    private final AuditLogService auditLogService;

    public TaxRateController(
        TaxRateService taxRateService,
        AdminSettingsRepository adminSettingsRepository,
        TaxRateRepository taxRateRepository,
        AuditLogService auditLogService
    ) {
        this.taxRateService = taxRateService;
        this.adminSettingsRepository = adminSettingsRepository;
        this.taxRateRepository = taxRateRepository;
        this.auditLogService = auditLogService;
    }

    public record DefaultProductGstRequest(@NotNull UUID taxRateUuid) {}

    @SalesAccess
    @RequiresPermission("TAX_RATES.VIEW")
    @GetMapping("/default-product-gst")
    public ResponseEntity<TaxRateResponse> getDefaultProductGst() {
        UUID configuredUuid = adminSettingsRepository.getDefaultProductTaxRateUuid();
        if (configuredUuid == null) {
            var zeroRate = taxRateRepository.findCurrentByGstRate(BigDecimal.ZERO, LocalDate.now())
                .orElseThrow(() -> new ApiException(TaxErrorCode.DEFAULT_PRODUCT_GST_NOT_CONFIGURED));
            configuredUuid = zeroRate.uuid();
            adminSettingsRepository.updateDefaultProductTaxRateUuid(configuredUuid);
        }

        TaxRateResponse rate = taxRateService.findByUuid(configuredUuid);
        if (!rate.active() || !"CURRENT".equals(rate.periodStatus())) {
            throw new ApiException(TaxErrorCode.TAX_RATE_NOT_VALID_FOR_DATE);
        }
        return ResponseEntity.ok(rate);
    }

    @AdminOnly
    @RequiresPermission("TAX_RATES.CREATE")
    @PutMapping("/default-product-gst")
    public ResponseEntity<TaxRateResponse> updateDefaultProductGst(
        @Valid @RequestBody DefaultProductGstRequest request
    ) {
        TaxRateResponse rate = taxRateService.findByUuid(request.taxRateUuid());
        if (!rate.active() || !"CURRENT".equals(rate.periodStatus())) {
            throw new ApiException(TaxErrorCode.TAX_RATE_NOT_VALID_FOR_DATE);
        }
        UUID oldUuid = adminSettingsRepository.getDefaultProductTaxRateUuid();
        adminSettingsRepository.updateDefaultProductTaxRateUuid(rate.uuid());
        auditLogService.log(
            "UPDATE",
            "TAX_DEFAULT_SETTINGS",
            "default-product-gst",
            "Updated default GST rate for new products to " + rate.taxName(),
            oldUuid != null ? Map.of("defaultTaxRateUuid", oldUuid.toString()) : null,
            Map.of("defaultTaxRateUuid", rate.uuid().toString(), "rateName", rate.taxName())
        );
        return ResponseEntity.ok(rate);
    }

    @AdminOnly
    @RequiresPermission("TAX_RATES.CREATE")
    @PostMapping
    public ResponseEntity<TaxRateResponse> create(
        @Valid @RequestBody TaxRateCreateRequest request
    ) {
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(taxRateService.create(request));
    }

    @Deprecated(since = "2.0")
    @DeprecatedUnpagedEndpoint(limit = 100, pagedUrl = "/api/v1/tax-rates/paged", deprecationDate = "2026-11-22T00:00:00Z")
    @SalesAccess
    @RequiresPermission("TAX_RATES.VIEW")
    @GetMapping
    public ResponseEntity<List<TaxRateResponse>> findAll() {
        return ResponseEntity.ok(taxRateService.findAll());
    }

    @SalesAccess
    @RequiresPermission("TAX_RATES.VIEW")
    @GetMapping("/paged")
    public ResponseEntity<PageResponse<TaxRateResponse>> findPaged(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(required = false) String search,
        @RequestParam(required = false) BigDecimal gstRate,
        @RequestParam(required = false) Boolean active,
        @RequestParam(required = false) String periodStatus,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveOn,
        @RequestParam(defaultValue = "effectiveFrom") String sortBy,
        @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(
            taxRateService.findPaged(page, size, search, gstRate, active, periodStatus, effectiveOn, sortBy, sortDir)
        );
    }

    @SalesAccess
    @RequiresPermission("TAX_RATES.VIEW")
    @GetMapping("/current")
    public ResponseEntity<List<TaxRateResponse>> findCurrent() {
        return ResponseEntity.ok(taxRateService.findCurrent());
    }

    @SalesAccess
    @RequiresPermission("TAX_RATES.VIEW")
    @GetMapping("/selectable")
    public ResponseEntity<List<TaxRateResponse>> findSelectable(
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveDate
    ) {
        return ResponseEntity.ok(taxRateService.findSelectable(effectiveDate));
    }

    @SalesAccess
    @RequiresPermission("TAX_RATES.VIEW")
    @GetMapping("/summary")
    public ResponseEntity<TaxSummaryResponse> getSummary() {
        return ResponseEntity.ok(taxRateService.getSummary());
    }

    @SalesAccess
    @RequiresPermission("TAX_RATES.VIEW")
    @GetMapping("/{uuid}")
    public ResponseEntity<TaxRateResponse> findByUuid(@PathVariable UUID uuid) {
        return ResponseEntity.ok(taxRateService.findByUuid(uuid));
    }

    @AdminOnly
    @RequiresPermission("TAX_RATES.UPDATE")
    @PutMapping("/{uuid}")
    public ResponseEntity<TaxRateResponse> update(
        @PathVariable UUID uuid,
        @Valid @RequestBody TaxRateUpdateRequest request
    ) {
        return ResponseEntity.ok(taxRateService.update(uuid, request));
    }

    @AdminOnly
    @RequiresPermission("TAX_RATES.UPDATE")
    @PostMapping("/{uuid}/close")
    public ResponseEntity<TaxRateResponse> closePeriod(
        @PathVariable UUID uuid,
        @Valid @RequestBody TaxRateCloseRequest request
    ) {
        return ResponseEntity.ok(taxRateService.closePeriod(uuid, request));
    }

    @AdminOnly
    @RequiresPermission("TAX_RATES.UPDATE")
    @PostMapping("/{uuid}/supersede")
    public ResponseEntity<TaxRateResponse> supersede(
        @PathVariable UUID uuid,
        @Valid @RequestBody TaxRateSupersedeRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(taxRateService.supersede(uuid, request));
    }
}
