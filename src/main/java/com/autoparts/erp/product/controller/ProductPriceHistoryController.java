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
            SELECT COALESCE(pp.mrp, pr.selling_price) AS mrp,
                   MAX(p.purchase_date) AS last_purchase_date,
                   SUM(pp.quantity) AS total_purchased_qty,
                   (ARRAY_AGG(s.supplier_name ORDER BY p.purchase_date DESC, p.id DESC))[1] AS last_supplier_name
            FROM purchase_products pp
            JOIN purchases p ON p.id = pp.purchase_id
            JOIN products pr ON pr.id = pp.product_id
            LEFT JOIN suppliers s ON s.id = p.supplier_id
            WHERE pp.product_id = ?
              AND p.status = 'RECEIVED'
              AND COALESCE(pp.mrp, pr.selling_price) IS NOT NULL
              AND COALESCE(pp.mrp, pr.selling_price) > 0
            GROUP BY COALESCE(pp.mrp, pr.selling_price)
            ORDER BY MAX(p.purchase_date) DESC, MAX(p.id) DESC
            LIMIT 5
            """, (rs, rowNum) -> new RecentMrpResponse(
                rs.getBigDecimal("mrp"),
                rs.getObject("last_purchase_date", LocalDate.class),
                rs.getBigDecimal("total_purchased_qty"),
                rs.getString("last_supplier_name")
            ), productId);

        if (!purchasedMrps.isEmpty()) {
            return purchasedMrps;
        }

        return jdbcTemplate.query("""
            SELECT selling_price AS mrp,
                   MAX(effective_at)::date AS last_purchase_date,
                   0::numeric AS total_purchased_qty,
                   (ARRAY_AGG(change_source ORDER BY effective_at DESC, id DESC))[1] AS last_supplier_name
            FROM product_price_history
            WHERE product_id = ?
              AND selling_price IS NOT NULL
              AND selling_price > 0
            GROUP BY selling_price
            ORDER BY MAX(effective_at) DESC, MAX(id) DESC
            LIMIT 5
            """, (rs, rowNum) -> new RecentMrpResponse(
                rs.getBigDecimal("mrp"),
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
        LocalDate lastPurchaseDate,
        BigDecimal totalPurchasedQty,
        String lastSupplierName
    ) {}
}
