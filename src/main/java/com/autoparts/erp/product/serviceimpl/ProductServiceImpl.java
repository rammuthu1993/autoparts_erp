package com.autoparts.erp.product.serviceimpl;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.auth.security.annotation.AdminOnly;
import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.auth.security.annotation.SalesAccess;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.common.util.PaginationUtils;
import com.autoparts.erp.common.exception.ApiException;
import com.autoparts.erp.inventory.service.MrpBatchService;
import com.autoparts.erp.product.dto.ProductCreateRequest;
import com.autoparts.erp.product.dto.ProductResponse;
import com.autoparts.erp.product.dto.ProductUpdateRequest;
import com.autoparts.erp.product.model.Product;
import com.autoparts.erp.product.model.ProductErrorCode;
import com.autoparts.erp.product.repository.ProductRepository;
import com.autoparts.erp.product.service.ProductService;
import com.autoparts.erp.tax.dto.ProductTaxMappingCreateRequest;
import com.autoparts.erp.tax.model.TaxErrorCode;
import com.autoparts.erp.tax.repository.TaxRateRepository;
import com.autoparts.erp.tax.service.ProductTaxMappingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class ProductServiceImpl implements ProductService {

    private static final String BARCODE_TYPE_CODE_128 = "CODE_128";

    private final ProductRepository repository;
    private final AuditLogService auditLogService;
    private final ProductTaxMappingService productTaxMappingService;
    private final TaxRateRepository taxRateRepository;
    private final MrpBatchService mrpBatchService;
    private com.autoparts.erp.settings.repository.AdminSettingsRepository adminSettingsRepository;

    @Autowired(required = false)
    public void setAdminSettingsRepository(
            com.autoparts.erp.settings.repository.AdminSettingsRepository adminSettingsRepository
    ) {
        this.adminSettingsRepository = adminSettingsRepository;
    }

    @Autowired
    public ProductServiceImpl(
            ProductRepository repository,
            AuditLogService auditLogService,
            ProductTaxMappingService productTaxMappingService,
            TaxRateRepository taxRateRepository,
            @Autowired(required = false) MrpBatchService mrpBatchService
    ) {
        this.repository = repository;
        this.auditLogService = auditLogService;
        this.productTaxMappingService = productTaxMappingService;
        this.taxRateRepository = taxRateRepository;
        this.mrpBatchService = mrpBatchService;
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("PRODUCTS.CREATE")
    public ProductResponse create(ProductCreateRequest request) {
        String productCode = request.productCode().trim().toUpperCase(java.util.Locale.ROOT);
        String name = request.name().trim().toUpperCase(java.util.Locale.ROOT);
        String partNo = request.partNo().trim();
        String unit = request.unit().trim();

        if (!repository.categoryExistsAndActive(request.categoryId())) {
            throw new ApiException(ProductErrorCode.CATEGORY_NOT_FOUND);
        }

        if (!repository.brandExistsAndActive(request.brandId())) {
            throw new ApiException(ProductErrorCode.BRAND_NOT_FOUND);
        }

        if (repository.existsByName(name)) {
            throw new ApiException(ProductErrorCode.PRODUCT_NAME_ALREADY_EXISTS);
        }

        if (request.purchasePrice() != null && request.sellingPrice() != null
                && request.sellingPrice().compareTo(java.math.BigDecimal.ZERO) > 0
                && request.purchasePrice().compareTo(request.sellingPrice()) > 0) {
            throw new IllegalArgumentException("Purchase price cannot be greater than MRP");
        }

        if (repository.existsByProductCode(productCode)) {
            throw new ApiException(ProductErrorCode.PRODUCT_CODE_ALREADY_EXISTS);
        }

        try {
            // CODE_128 barcode value is derived from the unique productCode.
            String barcode = productCode;

            BigDecimal initialQty = request.qty() != null ? request.qty() : BigDecimal.ZERO;

            Product product = repository.create(
                    UUID.randomUUID(),
                    productCode,
                    partNo,
                    name,
                    request.description(),
                    request.categoryId(),
                    request.brandId(),
                    request.purchasePrice(),
                    request.sellingPrice(),
                    initialQty,
                    request.minimumStock(),
                    unit,
                    barcode,
                    BARCODE_TYPE_CODE_128
            );

            if (request.purchasePercentage() != null || request.salesPercentage() != null) {
                repository.updatePricingPercentages(
                    product.id(),
                    request.purchasePercentage() != null ? request.purchasePercentage() : product.purchasePercentage(),
                    request.salesPercentage() != null ? request.salesPercentage() : product.salesPercentage()
                );
                product = repository.findByUuid(product.uuid()).orElse(product);
            }

            // Default policy for product creation: if no taxRateUuid is supplied,
            // resolve the configured default GST rate (initially 0.00%).
            LocalDate effectiveFrom = LocalDate.now();
            UUID resolvedTaxRateUuid = resolveDefaultTaxRateUuid(request.taxRateUuid(), effectiveFrom);

            productTaxMappingService.create(
                    product.uuid(),
                    new ProductTaxMappingCreateRequest(
                            resolvedTaxRateUuid,
                            request.hsnCode(),
                            effectiveFrom,
                            null
                    )
            );

            if (mrpBatchService != null && initialQty.compareTo(BigDecimal.ZERO) > 0) {
                mrpBatchService.restoreStock(product.id(), initialQty, product.sellingPrice(), "Opening Stock");
            }

            // Re-read after mapping creation so the create response includes GST fields.
            ProductResponse response = findByUuid(product.uuid());

            auditLogService.log(
                    "CREATE",
                    "PRODUCT",
                    response.productCode(),
                    "Product created",
                    null,
                    toAuditValues(response)
            );

            return response;

        } catch (DuplicateKeyException ex) {
            throw new ApiException(ProductErrorCode.INVALID_PRODUCT_DATA);
        }
    }

    @Override
    @SalesAccess
    @RequiresPermission("PRODUCTS.VIEW")
    public List<ProductResponse> findAll() {
        return repository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @SalesAccess
    @RequiresPermission("PRODUCTS.VIEW")
    public PageResponse<ProductResponse> findPaged(
            int page,
            int size,
            String search,
            Long categoryId,
            Long brandId,
            String sortBy,
            String sortDir
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        int offset = PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<ProductResponse> content = repository.findPaged(
                offset,
                safeSize,
                search,
                categoryId,
                brandId,
                sortBy,
                sortDir
        ).stream().map(this::toResponse).toList();

        long total = repository.countPaged(search, categoryId, brandId);

        return PageResponse.of(content, safePage, safeSize, total);
    }

    @Override
    @SalesAccess
    @RequiresPermission("PRODUCTS.VIEW")
    public ProductResponse findByUuid(UUID uuid) {
        Product product = repository.findByUuid(uuid)
                .orElseThrow(() ->
                        new ApiException(ProductErrorCode.PRODUCT_NOT_FOUND));
        return toResponse(product);
    }

    @Override
    @SalesAccess
    @RequiresPermission("PRODUCTS.VIEW")
    public ProductResponse findByBarcode(String barcode) {
        if (barcode == null || barcode.isBlank()) {
            throw new ApiException(ProductErrorCode.PRODUCT_NOT_FOUND);
        }
        Product product = repository.findActiveByBarcode(barcode.trim())
                .orElseThrow(() -> new ApiException(ProductErrorCode.PRODUCT_NOT_FOUND));
        return toResponse(product);
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("PRODUCTS.UPDATE")
    public ProductResponse update(UUID uuid, ProductUpdateRequest request) {
        Product existingProduct = repository.findByUuid(uuid)
                .orElseThrow(() ->
                        new ApiException(ProductErrorCode.PRODUCT_NOT_FOUND));

        ProductResponse oldResponse = toResponse(existingProduct);

        if (!repository.categoryExistsAndActive(request.categoryId())) {
            throw new ApiException(ProductErrorCode.CATEGORY_NOT_FOUND);
        }

        if (!repository.brandExistsAndActive(request.brandId())) {
            throw new ApiException(ProductErrorCode.BRAND_NOT_FOUND);
        }

        String productCode = request.productCode().trim().toUpperCase(java.util.Locale.ROOT);
        String name = request.name().trim().toUpperCase(java.util.Locale.ROOT);
        String partNo = request.partNo().trim();

        if (repository.existsByProductCodeExcludingUuid(productCode, uuid)) {
            throw new ApiException(ProductErrorCode.PRODUCT_CODE_ALREADY_EXISTS);
        }

        if (repository.existsByNameExcludingUuid(name, uuid)) {
            throw new ApiException(ProductErrorCode.PRODUCT_NAME_ALREADY_EXISTS);
        }

        if (request.purchasePrice() != null && request.sellingPrice() != null
                && request.sellingPrice().compareTo(java.math.BigDecimal.ZERO) > 0
                && request.purchasePrice().compareTo(request.sellingPrice()) > 0) {
            throw new IllegalArgumentException("Purchase price cannot be greater than MRP");
        }

        String oldCode = existingProduct.productCode();
        String existingBarcode = existingProduct.barcode();
        String newBarcode = (existingBarcode == null || existingBarcode.isBlank() || existingBarcode.equalsIgnoreCase(oldCode))
                ? productCode
                : existingBarcode;

        if (repository.existsByBarcodeExcludingUuid(newBarcode, uuid)) {
            throw new ApiException(ProductErrorCode.INVALID_PRODUCT_DATA);
        }

        try {
            boolean updated = repository.update(
                    uuid,
                    productCode,
                    partNo,
                    name,
                    request.description(),
                    request.categoryId(),
                    request.brandId(),
                    request.purchasePrice(),
                    request.sellingPrice(),
                    request.minimumStock(),
                    request.unit().trim(),
                    newBarcode
            );

            if (!updated) {
                throw new ApiException(ProductErrorCode.PRODUCT_NOT_FOUND);
            }

            if (request.purchasePercentage() != null || request.salesPercentage() != null) {
                Product afterUpdate = repository.findByUuid(uuid).orElse(existingProduct);
                java.math.BigDecimal targetPurchasePct = request.purchasePercentage() != null
                        ? request.purchasePercentage().setScale(2, java.math.RoundingMode.HALF_UP)
                        : afterUpdate.purchasePercentage();
                java.math.BigDecimal targetSalesPct = request.salesPercentage() != null
                        ? request.salesPercentage().setScale(2, java.math.RoundingMode.HALF_UP)
                        : afterUpdate.salesPercentage();
                repository.updatePricingPercentages(existingProduct.id(), targetPurchasePct, targetSalesPct);
            }

            ProductResponse updatedResponse = findByUuid(uuid);

            auditLogService.log(
                    "UPDATE",
                    "PRODUCT",
                    updatedResponse.productCode(),
                    "Product updated",
                    toAuditValues(oldResponse),
                    toAuditValues(updatedResponse)
            );

            return updatedResponse;

        } catch (DuplicateKeyException ex) {
            throw new ApiException(ProductErrorCode.INVALID_PRODUCT_DATA);
        }
    }

    private UUID resolveDefaultTaxRateUuid(UUID requestedTaxRateUuid, LocalDate effectiveFrom) {
        if (requestedTaxRateUuid != null) {
            return requestedTaxRateUuid;
        }
        if (adminSettingsRepository != null) {
            UUID configuredUuid = adminSettingsRepository.getDefaultProductTaxRateUuid();
            if (configuredUuid != null) {
                var rate = taxRateRepository.findByUuid(configuredUuid)
                        .orElseThrow(() -> new ApiException(TaxErrorCode.TAX_RATE_NOT_FOUND));
                if (!rate.active()) {
                    throw new ApiException(TaxErrorCode.TAX_RATE_NOT_FOUND);
                }
                return rate.uuid();
            }
        }
        return taxRateRepository.findCurrentByGstRate(BigDecimal.ZERO, effectiveFrom)
                .orElseThrow(() -> new ApiException(TaxErrorCode.TAX_RATE_NOT_FOUND))
                .uuid();
    }

    @Override
    @Transactional
    @AdminOnly
    @RequiresPermission("PRODUCTS.DEACTIVATE")
    public void deactivate(UUID uuid) {
        Product existingProduct = repository.findByUuid(uuid)
                .orElseThrow(() ->
                        new ApiException(ProductErrorCode.PRODUCT_NOT_FOUND));

        ProductResponse existingResponse = toResponse(existingProduct);

        boolean deactivated = repository.deactivate(uuid);

        if (!deactivated) {
            throw new ApiException(ProductErrorCode.PRODUCT_NOT_FOUND);
        }

        auditLogService.log(
                "DELETE",
                "PRODUCT",
                existingResponse.productCode(),
                "Product deactivated",
                toAuditValues(existingResponse),
                Map.of("active", false)
        );
    }

    private Map<String, Object> toAuditValues(ProductResponse product) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("productCode", product.productCode());
        values.put("partNo", product.partNo());
        values.put("name", product.name());
        values.put("description", product.description());
        values.put("categoryId", product.categoryId());
        values.put("brandId", product.brandId());
        values.put("purchasePrice", product.purchasePrice());
        values.put("sellingPrice", product.sellingPrice());
        values.put("minimumStock", product.minimumStock());
        values.put("unit", product.unit());
        values.put("barcode", product.barcode());
        values.put("barcodeType", product.barcodeType());
        values.put("taxRateUuid", product.taxRateUuid());
        values.put("taxName", product.taxName());
        values.put("gstRate", product.gstRate());
        values.put("hsnCode", product.hsnCode());
        values.put("active", product.active());
        return values;
    }

    private ProductResponse toResponse(Product product) {
        return new ProductResponse(
                product.id(),
                product.uuid(),
                product.productCode(),
                product.partNo(),
                product.name(),
                product.description(),
                product.categoryId(),
                product.categoryName(),
                product.brandId(),
                product.brandName(),
                product.purchasePrice(),
                product.sellingPrice(),
                product.purchasePercentage(),
                product.salesPercentage(),
                product.qty(),
                product.minimumStock(),
                product.unit(),
                product.barcode(),
                product.barcodeType(),
                product.active(),
                product.createdAt(),
                product.updatedAt(),
                product.taxRateUuid(),
                product.taxName(),
                product.hsnCode(),
                product.gstRate(),
                product.cgstRate(),
                product.sgstRate(),
                product.igstRate(),
                product.taxEffectiveFrom(),
                product.taxEffectiveTo()
        );
    }
}
