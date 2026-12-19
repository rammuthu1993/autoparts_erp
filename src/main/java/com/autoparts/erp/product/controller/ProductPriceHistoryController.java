package com.autoparts.erp.product.controller;

import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/products")
public class ProductPriceHistoryController {
    private final JdbcTemplate jdbcTemplate;

    public ProductPriceHistoryController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @RequiresPermission("PRODUCTS.VIEW")
    @GetMapping("/{productUuid}/price-history")
    public List<PriceHistoryResponse> findPriceHistory(@PathVariable UUID productUuid) {
        Long productId = jdbcTemplate.query(
            "SELECT id FROM products WHERE uuid = ?",
            rs -> rs.next() ? rs.getLong("id") : null,
            productUuid
        );
        if (productId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }

        return jdbcTemplate.query("""
            SELECT purchase_price, selling_price, effective_at, change_source
            FROM product_price_history
            WHERE product_id = ?
            ORDER BY effective_at DESC, id DESC
            """, (rs, rowNum) -> new PriceHistoryResponse(
                rs.getBigDecimal("purchase_price"),
                rs.getBigDecimal("selling_price"),
                rs.getObject("effective_at", OffsetDateTime.class),
                rs.getString("change_source")
            ), productId);
    }

    @RequiresPermission("PRODUCTS.VIEW")
    @GetMapping("/{productUuid}/recent-mrps")
    public List<RecentMrpResponse> findRecentMrps(@PathVariable UUID productUuid) {
        Long productId = jdbcTemplate.query(
            "SELECT id FROM products WHERE uuid = ?",
            rs -> rs.next() ? rs.getLong("id") : null,
            productUuid
        );
        if (productId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }

        List<RecentMrpResponse> purchasedMrps = jdbcTemplate.query("""
            SELECT COALESCE(
                       pp.mrp,
                       CASE
                           WHEN pp.purchase_percentage > 0 AND pp.purchase_percentage < 100 AND pp.purchase_price > 0
                           THEN ROUND(pp.purchase_price / (1 - pp.purchase_percentage / 100.0), 2)
                           ELSE pr.selling_price
                       END
                   ) AS mrp,
                   (ARRAY_AGG(pp.sales_percentage ORDER BY p.purchase_date DESC, p.id DESC))[1] AS sales_percentage,
                   MAX(p.purchase_date) AS last_purchase_date,
                   SUM(pp.quantity) AS total_purchased_qty,
                   COALESCE(s.supplier_name, 'Supplier') AS last_supplier_name
            FROM purchase_products pp
            JOIN purchases p ON p.id = pp.purchase_id
            JOIN products pr ON pr.id = pp.product_id
            LEFT JOIN suppliers s ON s.id = p.supplier_id
            WHERE pp.product_id = ?
              AND p.status = 'RECEIVED'
              AND COALESCE(pp.mrp, pr.selling_price) IS NOT NULL
              AND COALESCE(pp.mrp, pr.selling_price) > 0
            GROUP BY p.supplier_id,
                     s.supplier_name,
                     COALESCE(
                         pp.mrp,
                         CASE
                             WHEN pp.purchase_percentage > 0 AND pp.purchase_percentage < 100 AND pp.purchase_price > 0
                             THEN ROUND(pp.purchase_price / (1 - pp.purchase_percentage / 100.0), 2)
                             ELSE pr.selling_price
                         END
                     )
            ORDER BY MAX(p.purchase_date) DESC, MAX(p.id) DESC
            LIMIT 8
            """, (rs, rowNum) -> new RecentMrpResponse(
                rs.getBigDecimal("mrp"),
                rs.getBigDecimal("sales_percentage"),
                rs.getObject("last_purchase_date", LocalDate.class),
                rs.getBigDecimal("total_purchased_qty"),
                rs.getString("last_supplier_name")
            ), productId);

        if (!purchasedMrps.isEmpty()) {
            return purchasedMrps;
        }

        return jdbcTemplate.query("""
            SELECT pph.selling_price AS mrp,
                   MAX(pr.sales_percentage) AS sales_percentage,
                   MAX(pph.effective_at)::date AS last_purchase_date,
                   0::numeric AS total_purchased_qty,
                   (ARRAY_AGG(pph.change_source ORDER BY pph.effective_at DESC, pph.id DESC))[1] AS last_supplier_name
            FROM product_price_history pph
            JOIN products pr ON pr.id = pph.product_id
            WHERE pph.product_id = ?
              AND pph.selling_price IS NOT NULL
              AND pph.selling_price > 0
            GROUP BY pph.selling_price
            ORDER BY MAX(pph.effective_at) DESC, MAX(pph.id) DESC
            LIMIT 5
            """, (rs, rowNum) -> new RecentMrpResponse(
                rs.getBigDecimal("mrp"),
                rs.getBigDecimal("sales_percentage"),
                rs.getObject("last_purchase_date", LocalDate.class),
                rs.getBigDecimal("total_purchased_qty"),
                rs.getString("last_supplier_name")
            ), productId);
    }

    public record PriceHistoryResponse(
        BigDecimal purchasePrice,
        BigDecimal sellingPrice,
        OffsetDateTime effectiveAt,
        String changeSource
    ) {}

    public record RecentMrpResponse(
        BigDecimal mrp,
        BigDecimal salesPercentage,
        LocalDate lastPurchaseDate,
        BigDecimal totalPurchasedQty,
        String lastSupplierName
    ) {}
}
