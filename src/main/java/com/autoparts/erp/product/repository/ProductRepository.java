package com.autoparts.erp.product.repository;

import com.autoparts.erp.product.model.Product;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository {

    long nextProductCodeNumber();

    boolean categoryExistsAndActive(Long categoryId);

    boolean brandExistsAndActive(Long brandId);

    default Product create(
            UUID uuid,
            String productCode,
            String partNo,
            String name,
            String description,
            Long categoryId,
            Long brandId,
            BigDecimal purchasePrice,
            BigDecimal sellingPrice,
            BigDecimal minimumStock,
            String unit,
            String barcode,
            String barcodeType
    ) {
        return create(
                uuid, productCode, partNo, name, description,
                categoryId, brandId, purchasePrice, sellingPrice,
                BigDecimal.ZERO, minimumStock, unit, barcode, barcodeType
        );
    }

    Product create(
            UUID uuid,
            String productCode,
            String partNo,
            String name,
            String description,
            Long categoryId,
            Long brandId,
            BigDecimal purchasePrice,
            BigDecimal sellingPrice,
            BigDecimal qty,
            BigDecimal minimumStock,
            String unit,
            String barcode,
            String barcodeType
    );

    List<Product> findAll();

    List<Product> findPaged(
            int offset,
            int limit,
            String search,
            Long categoryId,
            Long brandId,
            String sortBy,
            String sortDir
    );

    long countPaged(
            String search,
            Long categoryId,
            Long brandId
    );

    Optional<Product> findByUuid(UUID uuid);

    Optional<Product> findActiveByBarcode(String barcode);

    default boolean update(
            UUID uuid,
            String partNo,
            String name,
            String description,
            Long categoryId,
            Long brandId,
            BigDecimal purchasePrice,
            BigDecimal sellingPrice,
            BigDecimal minimumStock,
            String unit
    ) {
        Product existing = findByUuid(uuid).orElse(null);
        if (existing == null) return false;
        return update(uuid, existing.productCode(), partNo, name, description, categoryId, brandId,
                purchasePrice, sellingPrice, minimumStock, unit, existing.barcode());
    }

    boolean update(
            UUID uuid,
            String productCode,
            String partNo,
            String name,
            String description,
            Long categoryId,
            Long brandId,
            BigDecimal purchasePrice,
            BigDecimal sellingPrice,
            BigDecimal minimumStock,
            String unit,
            String barcode
    );

    boolean deactivate(UUID uuid);

    boolean existsByName(String name);

    boolean existsByPartNo(String partNo);

    boolean existsByProductCode(String productCode);

    boolean existsByProductCodeExcludingUuid(String productCode, UUID uuid);

    boolean existsByBarcodeExcludingUuid(String barcode, UUID uuid);

    boolean existsByNameExcludingUuid(String name, UUID uuid);

    boolean existsByPartNoExcludingUuid(String partNo, UUID uuid);

    void lockProductForPricingUpdate(Long productId);

    void updateSalesPercentage(Long productId, java.math.BigDecimal salesPercentage);

    void updatePricingPercentages(Long productId, BigDecimal purchasePercentage, BigDecimal salesPercentage);
}
