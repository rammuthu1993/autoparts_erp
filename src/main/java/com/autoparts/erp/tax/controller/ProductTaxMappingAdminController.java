package com.autoparts.erp.tax.controller;

import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.auth.security.annotation.SalesAccess;
import com.autoparts.erp.tax.dto.BulkProductTaxAssignRequest;
import com.autoparts.erp.tax.dto.BulkProductTaxAssignResponse;
import com.autoparts.erp.tax.dto.ProductTaxMappingResponse;
import com.autoparts.erp.tax.service.ProductTaxMappingService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import com.autoparts.erp.common.exception.ApiException;
import com.autoparts.erp.product.repository.ProductRepository;
import com.autoparts.erp.tax.model.TaxErrorCode;
import com.autoparts.erp.tax.repository.TaxRateRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
@RestController
@RequestMapping("/api/v1/product-tax-mappings")
public class ProductTaxMappingAdminController {

    private final ProductTaxMappingService mappingService;
    private ProductRepository productRepository;
    private TaxRateRepository taxRateRepository;

    public ProductTaxMappingAdminController(ProductTaxMappingService mappingService) {
        this.mappingService = mappingService;
    }

    @Autowired(required = false)
    public void setProductRepository(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Autowired(required = false)
    public void setTaxRateRepository(TaxRateRepository taxRateRepository) {
        this.taxRateRepository = taxRateRepository;
    }

    public record BulkGstPreviewRequest(
        @NotBlank String targetScope,
        UUID sourceTaxRateUuid,
        @NotNull UUID newTaxRateUuid,
        LocalDate effectiveFrom
    ) {}

    public record BulkGstPreviewResponse(
        int affectedCount,
        int excludedCount,
        String newTaxRateName,
        Map<String, Integer> currentDistribution,
        List<UUID> affectedProductUuids
    ) {}

    @AdminOrManager
    @RequiresPermission("PRODUCT_TAX_MAPPINGS.MANAGE")
    @PostMapping("/bulk-assign/preview")
    public ResponseEntity<BulkGstPreviewResponse> previewBulkAssign(
        @Valid @RequestBody BulkGstPreviewRequest request
    ) {
        var newRate = taxRateRepository.findByUuid(request.newTaxRateUuid())
            .orElseThrow(() -> new ApiException(
                TaxErrorCode.TAX_RATE_NOT_FOUND
            ));
        var products = productRepository.findAll();
        var distribution = new LinkedHashMap<String, Integer>();
        var affectedUuids = new ArrayList<UUID>();
        int excluded = 0;

        for (var p : products) {
            if (!p.active()) {
                excluded++;
                continue;
            }
            ProductTaxMappingResponse currentMapping = null;
            try {
                currentMapping = mappingService.findCurrentByProductUuid(p.uuid());
            } catch (ApiException ignored) {
                currentMapping = null;
            }
            String rateLabel = currentMapping != null ? currentMapping.taxName() : "Unmapped";
            boolean matches = switch (request.targetScope()) {
                case "ALL_ACTIVE" -> true;
                case "UNMAPPED" -> currentMapping == null;
                case "BY_CURRENT_RATE" -> currentMapping != null
                    && request.sourceTaxRateUuid() != null
                    && request.sourceTaxRateUuid().equals(currentMapping.taxRateUuid());
                default -> false;
            };
            if (matches) {
                affectedUuids.add(p.uuid());
                distribution.merge(rateLabel, 1, Integer::sum);
            }
        }
        return ResponseEntity.ok(new BulkGstPreviewResponse(
            affectedUuids.size(),
            excluded,
            newRate.taxName(),
            distribution,
            affectedUuids
        ));
    }

    @SalesAccess
    @RequiresPermission("TAX_RATES.VIEW")
    @GetMapping("/{mappingUuid}")
    public ResponseEntity<ProductTaxMappingResponse> findByUuid(@PathVariable UUID mappingUuid) {
        return ResponseEntity.ok(mappingService.findByUuid(mappingUuid));
    }

    @AdminOrManager
    @RequiresPermission("PRODUCT_TAX_MAPPINGS.MANAGE")
    @PostMapping("/bulk-assign")
    public ResponseEntity<BulkProductTaxAssignResponse> bulkAssign(
        @Valid @RequestBody BulkProductTaxAssignRequest request
    ) {
        return ResponseEntity.ok(mappingService.bulkAssign(request));
    }
}
