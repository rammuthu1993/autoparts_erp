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

@RestController
@RequestMapping("/api/v1/product-tax-mappings")
public class ProductTaxMappingAdminController {

    private final ProductTaxMappingService mappingService;
    private com.autoparts.erp.product.repository.ProductRepository productRepository;
    private com.autoparts.erp.tax.repository.TaxRateRepository taxRateRepository;

    public ProductTaxMappingAdminController(ProductTaxMappingService mappingService) {
        this.mappingService = mappingService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setProductRepository(com.autoparts.erp.product.repository.ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTaxRateRepository(com.autoparts.erp.tax.repository.TaxRateRepository taxRateRepository) {
        this.taxRateRepository = taxRateRepository;
    }

    public record BulkGstPreviewRequest(
        @jakarta.validation.constraints.NotBlank String targetScope,
        UUID sourceTaxRateUuid,
        @jakarta.validation.constraints.NotNull UUID newTaxRateUuid,
        java.time.LocalDate effectiveFrom
    ) {}

    public record BulkGstPreviewResponse(
        int affectedCount,
        int excludedCount,
        String newTaxRateName,
        java.util.Map<String, Integer> currentDistribution,
        java.util.List<UUID> affectedProductUuids
    ) {}

    @AdminOrManager
    @RequiresPermission("PRODUCT_TAX_MAPPINGS.MANAGE")
    @PostMapping("/bulk-assign/preview")
    public ResponseEntity<BulkGstPreviewResponse> previewBulkAssign(
        @Valid @RequestBody BulkGstPreviewRequest request
    ) {
        var newRate = taxRateRepository.findByUuid(request.newTaxRateUuid())
            .orElseThrow(() -> new com.autoparts.erp.common.exception.ApiException(
                com.autoparts.erp.tax.model.TaxErrorCode.TAX_RATE_NOT_FOUND
            ));
        var products = productRepository.findAll();
        var distribution = new java.util.LinkedHashMap<String, Integer>();
        var affectedUuids = new java.util.ArrayList<UUID>();
        int excluded = 0;

        for (var p : products) {
            if (!p.active()) {
                excluded++;
                continue;
            }
            com.autoparts.erp.tax.dto.ProductTaxMappingResponse currentMapping = null;
            try {
                currentMapping = mappingService.findCurrentByProductUuid(p.uuid());
            } catch (com.autoparts.erp.common.exception.ApiException ignored) {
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
