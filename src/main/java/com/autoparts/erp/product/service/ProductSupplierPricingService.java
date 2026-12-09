package com.autoparts.erp.product.service;

import com.autoparts.erp.product.repository.ProductRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

@Service
public class ProductSupplierPricingService {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final ProductRepository productRepository;

    public ProductSupplierPricingService(
            NamedParameterJdbcTemplate jdbcTemplate,
            ProductRepository productRepository) {
        this.jdbcTemplate = jdbcTemplate;
        this.productRepository = productRepository;
    }

    public static BigDecimal calculatePurchasePercentage(BigDecimal mrp, BigDecimal purchaseRate) {
        if (mrp == null || mrp.compareTo(BigDecimal.ZERO) <= 0 || purchaseRate == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return mrp.subtract(purchaseRate)
            .divide(mrp, 6, RoundingMode.HALF_UP)
            .multiply(BigDecimal.valueOf(100))
            .setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal calculateSalesPercentage(BigDecimal purchasePercentage) {
        if (purchasePercentage == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return purchasePercentage.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
    }

    @Transactional
    public void upsertSupplierPricing(Long productId, Long supplierId, BigDecimal purchaseRate, Long purchaseId) {
        upsertSupplierPricing(productId, supplierId, purchaseRate, null, null, purchaseId);
    }

    @Transactional
    public void upsertSupplierPricing(
            Long productId,
            Long supplierId,
            BigDecimal purchaseRate,
            BigDecimal explicitPurchasePct,
            BigDecimal explicitSalesPct,
            Long purchaseId) {
        if (productId == null || supplierId == null || purchaseRate == null) {
            return;
        }
        // Acquire row-level lock on product to prevent concurrent supplier pricing race conditions
        productRepository.lockProductForPricingUpdate(productId);

        BigDecimal mrp = jdbcTemplate.query(
            "SELECT selling_price FROM products WHERE id = :productId",
            new MapSqlParameterSource("productId", productId),
            (rs, rowNum) -> rs.getBigDecimal("selling_price")
        ).stream().findFirst().orElse(BigDecimal.ZERO);

        BigDecimal purchasePct = explicitPurchasePct != null
            ? explicitPurchasePct.setScale(2, RoundingMode.HALF_UP)
            : calculatePurchasePercentage(mrp, purchaseRate);
        BigDecimal salesPct = explicitSalesPct != null
            ? explicitSalesPct.setScale(2, RoundingMode.HALF_UP)
            : calculateSalesPercentage(purchasePct);

        jdbcTemplate.update("""
            INSERT INTO product_supplier_pricing (
                product_id, supplier_id, purchase_rate, purchase_percentage, sales_percentage,
                active, last_purchase_id, created_at, updated_at
            ) VALUES (
                :productId, :supplierId, :purchaseRate, :purchasePercentage, :salesPercentage,
                TRUE, :purchaseId, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
            )
            ON CONFLICT (product_id, supplier_id) DO UPDATE SET
                purchase_rate = EXCLUDED.purchase_rate,
                purchase_percentage = EXCLUDED.purchase_percentage,
                sales_percentage = EXCLUDED.sales_percentage,
                active = TRUE,
                last_purchase_id = EXCLUDED.last_purchase_id,
                updated_at = CURRENT_TIMESTAMP
            """, new MapSqlParameterSource()
                .addValue("productId", productId)
                .addValue("supplierId", supplierId)
                .addValue("purchaseRate", purchaseRate)
                .addValue("purchasePercentage", purchasePct)
                .addValue("salesPercentage", salesPct)
                .addValue("purchaseId", purchaseId));

        recalculateMinimumSalesPercentageLocked(productId);
    }

    @Transactional
    public void deactivateSupplierPricing(Long productId, Long supplierId) {
        if (productId == null || supplierId == null) {
            return;
        }
        productRepository.lockProductForPricingUpdate(productId);
        jdbcTemplate.update("""
            UPDATE product_supplier_pricing
            SET active = FALSE, updated_at = CURRENT_TIMESTAMP
            WHERE product_id = :productId AND supplier_id = :supplierId
            """, new MapSqlParameterSource()
                .addValue("productId", productId)
                .addValue("supplierId", supplierId));
        recalculateMinimumSalesPercentageLocked(productId);
    }

    @Transactional
    public void recalculateMinimumSalesPercentage(Long productId) {
        if (productId == null) {
            return;
        }
        productRepository.lockProductForPricingUpdate(productId);
        recalculateMinimumSalesPercentageLocked(productId);
    }

    private void recalculateMinimumSalesPercentageLocked(Long productId) {
        BigDecimal minSupplierSalesPct = jdbcTemplate.query("""
            SELECT MIN(sales_percentage) AS min_sales_pct
            FROM product_supplier_pricing
            WHERE product_id = :productId AND active = TRUE
            """, new MapSqlParameterSource("productId", productId),
            (rs, rowNum) -> rs.getBigDecimal("min_sales_pct")
        ).stream().findFirst().orElse(null);

        Map<String, Object> row = jdbcTemplate.queryForMap(
            "SELECT purchase_price, selling_price, sales_percentage FROM products WHERE id = :productId",
            new MapSqlParameterSource("productId", productId)
        );
        BigDecimal currentSalesPct = (BigDecimal) row.get("sales_percentage");

        if (minSupplierSalesPct != null) {
            if (currentSalesPct == null
                    || currentSalesPct.compareTo(BigDecimal.ZERO) <= 0
                    || minSupplierSalesPct.compareTo(currentSalesPct) < 0) {
                productRepository.updateSalesPercentage(productId, minSupplierSalesPct);
            }
        } else if (currentSalesPct == null || currentSalesPct.compareTo(BigDecimal.ZERO) <= 0) {
            BigDecimal purchasePrice = (BigDecimal) row.get("purchase_price");
            BigDecimal mrp = (BigDecimal) row.get("selling_price");
            BigDecimal fallbackSalesPct = calculateSalesPercentage(calculatePurchasePercentage(mrp, purchasePrice));
            productRepository.updateSalesPercentage(productId, fallbackSalesPct);
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getSupplierPricingForProduct(Long productId) {
        return jdbcTemplate.queryForList("""
            SELECT psp.id, psp.supplier_id, s.name AS supplier_name,
                   psp.purchase_rate, psp.purchase_percentage, psp.sales_percentage,
                   psp.active, psp.updated_at
            FROM product_supplier_pricing psp
            JOIN suppliers s ON s.id = psp.supplier_id
            WHERE psp.product_id = :productId
            ORDER BY psp.sales_percentage ASC, s.name ASC
            """, new MapSqlParameterSource("productId", productId));
    }
}
