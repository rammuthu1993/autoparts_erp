package com.autoparts.erp.inventory.repositoryimpl;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.inventory.repository.MrpBatchRepository;
import com.autoparts.erp.inventory.service.MrpBatchService.ActiveMrpView;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchResponse;
import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchSummary;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class MrpBatchRepositoryImpl implements MrpBatchRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public MrpBatchRepositoryImpl(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> findPurchaseSupplierName(Long purchaseId) {
        List<String> names = jdbc.queryForList("""
                SELECT COALESCE(s.supplier_name, 'Supplier')
                FROM purchases p
                LEFT JOIN suppliers s ON s.id = p.supplier_id
                WHERE p.id = :purchaseId
                """, Map.of("purchaseId", purchaseId), String.class);
        return names.stream().findFirst();
    }

    @Override
    public Optional<BigDecimal> findPurchaseProductResolvedMrp(Long purchaseProductId) {
        List<BigDecimal> mrps = jdbc.queryForList("""
                SELECT COALESCE(
                    pp.mrp,
                    CASE
                        WHEN pp.purchase_percentage > 0 AND pp.purchase_percentage < 100 AND pp.purchase_price > 0
                        THEN ROUND(pp.purchase_price / (1 - pp.purchase_percentage / 100.0), 2)
                        ELSE pr.selling_price
                    END
                )
                FROM purchase_products pp
                JOIN products pr ON pr.id = pp.product_id
                WHERE pp.id = :id
                """, Map.of("id", purchaseProductId), BigDecimal.class);
        return mrps.stream().findFirst();
    }

    @Override
    public Optional<BigDecimal> findLatestKnownMrp(Long productId) {
        List<BigDecimal> mrps = jdbc.queryForList("""
                SELECT mrp
                FROM inventory_mrp_batches
                WHERE product_id = :productId
                ORDER BY last_purchase_date DESC NULLS LAST, id DESC
                LIMIT 1
                """, Map.of("productId", productId), BigDecimal.class);
        return mrps.stream().findFirst();
    }

    @Override
    public Optional<BigDecimal> findProductSellingPrice(Long productId) {
        List<BigDecimal> prices = jdbc.queryForList(
                "SELECT selling_price FROM products WHERE id = :productId",
                Map.of("productId", productId),
                BigDecimal.class
        );
        return prices.stream().findFirst();
    }

    @Override
    public Optional<Long> findProductIdByUuid(UUID productUuid) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM products WHERE uuid = :productUuid",
                Map.of("productUuid", productUuid),
                Long.class
        );
        return ids.stream().findFirst();
    }

    @Override
    public Optional<MrpBatchResponse> findByProductIdAndMrp(Long productId, BigDecimal mrp) {
        List<MrpBatchResponse> rows = jdbc.query("""
                SELECT b.uuid, p.uuid AS product_uuid, p.product_code, p.part_no,
                       p.name AS product_name, pb.name AS brand_name, p.unit,
                       b.mrp, b.purchase_price AS purchase_rate, b.sales_percentage, b.last_supplier_name, b.last_purchase_date,
                       b.qty_received, b.qty_remaining, b.status, b.updated_at
                FROM inventory_mrp_batches b
                JOIN products p ON p.id = b.product_id
                LEFT JOIN product_brands pb ON pb.id = p.brand_id
                WHERE b.product_id = :productId
                  AND b.mrp = :mrp
                """, new MapSqlParameterSource()
                .addValue("productId", productId)
                .addValue("mrp", mrp), (rs, rowNum) -> mapBatchResponse(rs));
        return rows.stream().findFirst();
    }

    @Override
    public void addProductStockAndRecordMovement(Long productId, BigDecimal qtyDelta, String notes) {
        if (qtyDelta == null || qtyDelta.compareTo(BigDecimal.ZERO) == 0) {
            return;
        }
        Map<String, Object> updated = jdbc.queryForMap("""
                UPDATE products
                SET qty = GREATEST(0, qty + :qtyDelta),
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :productId
                RETURNING (qty - :qtyDelta) AS qty_before, qty AS qty_after
                """, new MapSqlParameterSource()
                .addValue("productId", productId)
                .addValue("qtyDelta", qtyDelta));

        BigDecimal qtyBefore = (BigDecimal) updated.get("qty_before");
        BigDecimal qtyAfter = (BigDecimal) updated.get("qty_after");

        jdbc.update("""
                INSERT INTO inventory_movements (
                    uuid, product_id, movement_type, reference_type, reference_id,
                    quantity_change, quantity_before, quantity_after, notes
                ) VALUES (
                    :uuid, :productId, 'ADJUSTMENT', 'ADJUSTMENT', :productId,
                    :qtyChange, :qtyBefore, :qtyAfter, :notes
                )
                """, new MapSqlParameterSource()
                .addValue("uuid", UUID.randomUUID())
                .addValue("productId", productId)
                .addValue("qtyChange", qtyDelta)
                .addValue("qtyBefore", qtyBefore != null ? qtyBefore : BigDecimal.ZERO)
                .addValue("qtyAfter", qtyAfter != null ? qtyAfter : BigDecimal.ZERO)
                .addValue("notes", notes));
    }

    @Override
    public void upsertReceiptBatch(
            Long productId,
            BigDecimal mrp,
            BigDecimal purchasePrice,
            BigDecimal salesPercentage,
            String supplierName,
            LocalDate purchaseDate,
            Long purchaseId,
            BigDecimal qty
    ) {
        jdbc.update("""
                INSERT INTO inventory_mrp_batches (
                    uuid, product_id, mrp, purchase_price, sales_percentage, last_supplier_name,
                    last_purchase_date, last_purchase_id, qty_received, qty_remaining, status
                ) VALUES (
                    :uuid, :productId, :mrp, :purchasePrice, :salesPercentage, :supplierName,
                    :purchaseDate, :purchaseId, :qty, :qty, 'ACTIVE'
                )
                ON CONFLICT (product_id, mrp) DO UPDATE SET
                    purchase_price = CASE
                        WHEN EXCLUDED.purchase_price IS NULL THEN inventory_mrp_batches.purchase_price
                        WHEN inventory_mrp_batches.purchase_price IS NULL OR inventory_mrp_batches.qty_remaining <= 0 THEN EXCLUDED.purchase_price
                        ELSE ROUND(
                            ((inventory_mrp_batches.qty_remaining * inventory_mrp_batches.purchase_price)
                             + (EXCLUDED.qty_remaining * EXCLUDED.purchase_price))
                            / NULLIF(inventory_mrp_batches.qty_remaining + EXCLUDED.qty_remaining, 0),
                            2
                        )
                    END,
                    qty_received = inventory_mrp_batches.qty_received + EXCLUDED.qty_received,
                    qty_remaining = inventory_mrp_batches.qty_remaining + EXCLUDED.qty_remaining,
                    sales_percentage = COALESCE(EXCLUDED.sales_percentage, inventory_mrp_batches.sales_percentage),
                    last_supplier_name = COALESCE(EXCLUDED.last_supplier_name, inventory_mrp_batches.last_supplier_name),
                    last_purchase_date = COALESCE(EXCLUDED.last_purchase_date, inventory_mrp_batches.last_purchase_date),
                    last_purchase_id = COALESCE(EXCLUDED.last_purchase_id, inventory_mrp_batches.last_purchase_id),
                    status = 'ACTIVE',
                    updated_at = CURRENT_TIMESTAMP
                """, new MapSqlParameterSource()
                .addValue("uuid", UUID.randomUUID())
                .addValue("productId", productId)
                .addValue("mrp", mrp)
                .addValue("purchasePrice", purchasePrice)
                .addValue("salesPercentage", salesPercentage)
                .addValue("supplierName", supplierName)
                .addValue("purchaseDate", purchaseDate)
                .addValue("purchaseId", purchaseId)
                .addValue("qty", qty));
    }

    @Override
    public List<ActiveBatchRow> lockActiveBatchesForMrp(Long productId, BigDecimal mrp) {
        return jdbc.query("""
                SELECT id, qty_remaining
                FROM inventory_mrp_batches
                WHERE product_id = :productId
                  AND mrp = :mrp
                  AND status = 'ACTIVE'
                  AND qty_remaining > 0
                FOR UPDATE
                """, new MapSqlParameterSource()
                .addValue("productId", productId)
                .addValue("mrp", mrp), (rs, rowNum) -> new ActiveBatchRow(
                rs.getLong("id"),
                rs.getBigDecimal("qty_remaining")
        ));
    }

    @Override
    public List<ActiveBatchRow> lockActiveBatchesFifo(Long productId) {
        return jdbc.query("""
                SELECT id, qty_remaining
                FROM inventory_mrp_batches
                WHERE product_id = :productId
                  AND status = 'ACTIVE'
                  AND qty_remaining > 0
                ORDER BY last_purchase_date ASC NULLS FIRST, id ASC
                FOR UPDATE
                """, Map.of("productId", productId), (rs, rowNum) -> new ActiveBatchRow(
                rs.getLong("id"),
                rs.getBigDecimal("qty_remaining")
        ));
    }

    @Override
    public void updateBatchRemainingQty(long batchId, BigDecimal nextQty) {
        jdbc.update("""
                UPDATE inventory_mrp_batches
                SET qty_remaining = :nextQty,
                    status = CASE WHEN :nextQty <= 0 THEN 'EXHAUSTED' ELSE 'ACTIVE' END,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                """, new MapSqlParameterSource()
                .addValue("id", batchId)
                .addValue("nextQty", nextQty));
    }

    @Override
    public void upsertRestoreBatch(Long productId, BigDecimal mrp, String sourceLabel, BigDecimal qty) {
        jdbc.update("""
                INSERT INTO inventory_mrp_batches (
                    uuid, product_id, mrp, last_supplier_name,
                    last_purchase_date, qty_received, qty_remaining, status
                ) VALUES (
                    :uuid, :productId, :mrp, :sourceLabel,
                    CURRENT_DATE, :qty, :qty, 'ACTIVE'
                )
                ON CONFLICT (product_id, mrp) DO UPDATE SET
                    qty_remaining = inventory_mrp_batches.qty_remaining + EXCLUDED.qty_remaining,
                    status = 'ACTIVE',
                    updated_at = CURRENT_TIMESTAMP
                """, new MapSqlParameterSource()
                .addValue("uuid", UUID.randomUUID())
                .addValue("productId", productId)
                .addValue("mrp", mrp)
                .addValue("sourceLabel", sourceLabel)
                .addValue("qty", qty));
    }

    @Override
    public List<ActiveMrpView> findActiveMrps(Long productId) {
        return jdbc.query("""
                SELECT mrp, sales_percentage, last_purchase_date, qty_remaining, last_supplier_name, status
                FROM inventory_mrp_batches
                WHERE product_id = :productId
                  AND status = 'ACTIVE'
                  AND qty_remaining > 0
                ORDER BY last_purchase_date DESC NULLS LAST, id DESC
                """, new MapSqlParameterSource("productId", productId), (rs, rowNum) -> new ActiveMrpView(
                rs.getBigDecimal("mrp"),
                rs.getBigDecimal("sales_percentage"),
                rs.getObject("last_purchase_date", LocalDate.class),
                rs.getBigDecimal("qty_remaining"),
                rs.getString("last_supplier_name"),
                rs.getString("status")
        ));
    }

    @Override
    public PageResponse<MrpBatchResponse> listPaged(String status, String search, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("limit", safeSize)
                .addValue("offset", safePage * safeSize);

        StringBuilder where = new StringBuilder("WHERE 1=1");
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status.trim())) {
            where.append(" AND b.status = :status");
            params.addValue("status", status.trim().toUpperCase());
        }
        if (search != null && !search.isBlank()) {
            String trimmed = search.trim();
            where.append("""
                     AND (
                        LOWER(p.name) LIKE :pattern
                        OR LOWER(p.product_code) LIKE :pattern
                        OR LOWER(COALESCE(p.part_no, '')) LIKE :pattern
                        OR p.barcode = :exactSearch
                        OR LOWER(COALESCE(pb.name, '')) LIKE :pattern
                        OR LOWER(COALESCE(b.last_supplier_name, '')) LIKE :pattern
                     )
                    """);
            params.addValue("pattern", "%" + trimmed.toLowerCase() + "%");
            params.addValue("exactSearch", trimmed);
        }

        Long total = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM inventory_mrp_batches b
                JOIN products p ON p.id = b.product_id
                LEFT JOIN product_brands pb ON pb.id = p.brand_id
                """ + where, params, Long.class);

        List<MrpBatchResponse> rows = jdbc.query("""
                SELECT b.uuid, p.uuid AS product_uuid, p.product_code, p.part_no,
                       p.name AS product_name, pb.name AS brand_name, p.unit,
                       b.mrp, b.purchase_price AS purchase_rate, b.sales_percentage, b.last_supplier_name, b.last_purchase_date,
                       b.qty_received, b.qty_remaining, b.status, b.updated_at
                FROM inventory_mrp_batches b
                JOIN products p ON p.id = b.product_id
                LEFT JOIN product_brands pb ON pb.id = p.brand_id
                """ + where + """
                 ORDER BY
                    CASE b.status WHEN 'ACTIVE' THEN 0 WHEN 'INACTIVE' THEN 1 ELSE 2 END ASC,
                    b.last_purchase_date DESC NULLS LAST,
                    b.id DESC
                LIMIT :limit OFFSET :offset
                """, params, (rs, rowNum) -> mapBatchResponse(rs));

        return PageResponse.of(rows, safePage, safeSize, total != null ? total : 0L);
    }

    @Override
    public MrpBatchSummary getSummary() {
        return jdbc.queryForObject("""
                SELECT
                    COUNT(*) FILTER (WHERE status = 'ACTIVE') AS active_count,
                    COUNT(*) FILTER (WHERE status = 'EXHAUSTED') AS exhausted_count,
                    COUNT(*) FILTER (WHERE status = 'INACTIVE') AS inactive_count,
                    COALESCE(SUM(qty_remaining) FILTER (WHERE status = 'ACTIVE'), 0) AS total_active_qty,
                    COALESCE(SUM(mrp * qty_remaining) FILTER (WHERE status = 'ACTIVE'), 0) AS total_active_value
                FROM inventory_mrp_batches
                """, Map.of(), (rs, rowNum) -> new MrpBatchSummary(
                rs.getLong("active_count"),
                rs.getLong("exhausted_count"),
                rs.getLong("inactive_count"),
                rs.getBigDecimal("total_active_qty"),
                rs.getBigDecimal("total_active_value")
        ));
    }

    @Override
    public Optional<MrpBatchResponse> findByUuid(UUID uuid) {
        List<MrpBatchResponse> rows = jdbc.query("""
                SELECT b.uuid, p.uuid AS product_uuid, p.product_code, p.part_no,
                       p.name AS product_name, pb.name AS brand_name, p.unit,
                       b.mrp, b.purchase_price AS purchase_rate, b.sales_percentage, b.last_supplier_name, b.last_purchase_date,
                       b.qty_received, b.qty_remaining, b.status, b.updated_at
                FROM inventory_mrp_batches b
                JOIN products p ON p.id = b.product_id
                LEFT JOIN product_brands pb ON pb.id = p.brand_id
                WHERE b.uuid = :uuid
                """, Map.of("uuid", uuid), (rs, rowNum) -> mapBatchResponse(rs));
        return rows.stream().findFirst();
    }

    @Override
    public Optional<EditableBatch> lockEditableBatch(UUID uuid) {
        List<EditableBatch> rows = jdbc.query("""
                SELECT id, product_id, purchase_price, mrp, qty_received, qty_remaining
                FROM inventory_mrp_batches
                WHERE uuid = :uuid
                FOR UPDATE
                """, Map.of("uuid", uuid), (rs, rowNum) -> new EditableBatch(
                rs.getLong("id"),
                rs.getLong("product_id"),
                rs.getBigDecimal("purchase_price"),
                rs.getBigDecimal("mrp"),
                rs.getBigDecimal("qty_received"),
                rs.getBigDecimal("qty_remaining")
        ));
        return rows.stream().findFirst();
    }

    @Override
    public boolean existsOtherBatchWithMrp(Long productId, BigDecimal mrp, UUID excludedUuid) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM inventory_mrp_batches
                    WHERE product_id = :productId
                      AND mrp = :mrp
                      AND uuid <> :uuid
                )
                """, new MapSqlParameterSource()
                .addValue("productId", productId)
                .addValue("mrp", mrp)
                .addValue("uuid", excludedUuid), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public int updateBatchDetails(
            UUID uuid,
            BigDecimal purchaseRate,
            BigDecimal mrp,
            BigDecimal qtyReceived,
            BigDecimal qtyRemaining
    ) {
        return jdbc.update("""
                UPDATE inventory_mrp_batches
                SET purchase_price = :purchaseRate,
                    mrp = :mrp,
                    qty_received = :qtyReceived,
                    qty_remaining = :qtyRemaining,
                    status = CASE
                        WHEN status = 'INACTIVE' THEN 'INACTIVE'
                        WHEN :qtyRemaining <= 0 THEN 'EXHAUSTED'
                        ELSE 'ACTIVE'
                    END,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("purchaseRate", purchaseRate)
                .addValue("mrp", mrp)
                .addValue("qtyReceived", qtyReceived)
                .addValue("qtyRemaining", qtyRemaining));
    }

    @Override
    public int updateStatus(UUID uuid, String status) {
        return jdbc.update("""
                UPDATE inventory_mrp_batches
                SET status = :status,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("status", status));
    }

    @Override
    public Optional<Long> findProductIdByBatchUuid(UUID batchUuid) {
        List<Long> ids = jdbc.queryForList(
                "SELECT product_id FROM inventory_mrp_batches WHERE uuid = :uuid",
                Map.of("uuid", batchUuid),
                Long.class
        );
        return ids.stream().findFirst();
    }

    @Override
    public Optional<LockedBatch> lockBatchByUuidForUpdate(UUID batchUuid) {
        List<LockedBatch> rows = jdbc.query("""
                SELECT b.id, b.uuid, b.product_id, p.uuid AS product_uuid,
                       b.purchase_price, b.mrp, b.qty_received, b.qty_remaining, b.status
                FROM inventory_mrp_batches b
                JOIN products p ON p.id = b.product_id
                WHERE b.uuid = :uuid
                FOR UPDATE OF b
                """, Map.of("uuid", batchUuid), (rs, rowNum) -> new LockedBatch(
                rs.getLong("id"),
                rs.getObject("uuid", UUID.class),
                rs.getLong("product_id"),
                rs.getObject("product_uuid", UUID.class),
                rs.getBigDecimal("purchase_price"),
                rs.getBigDecimal("mrp"),
                rs.getBigDecimal("qty_received"),
                rs.getBigDecimal("qty_remaining"),
                rs.getString("status")
        ));
        return rows.stream().findFirst();
    }

    @Override
    public List<LockedBatch> lockProductBatchesForUpdate(Long productId) {
        return jdbc.query("""
                SELECT b.id, b.uuid, b.product_id, p.uuid AS product_uuid,
                       b.purchase_price, b.mrp, b.qty_received, b.qty_remaining, b.status
                FROM inventory_mrp_batches b
                JOIN products p ON p.id = b.product_id
                WHERE b.product_id = :productId
                ORDER BY b.id ASC
                FOR UPDATE OF b
                """, Map.of("productId", productId), (rs, rowNum) -> new LockedBatch(
                rs.getLong("id"),
                rs.getObject("uuid", UUID.class),
                rs.getLong("product_id"),
                rs.getObject("product_uuid", UUID.class),
                rs.getBigDecimal("purchase_price"),
                rs.getBigDecimal("mrp"),
                rs.getBigDecimal("qty_received"),
                rs.getBigDecimal("qty_remaining"),
                rs.getString("status")
        ));
    }

    @Override
    public List<MrpBatchResponse> findByProductUuid(UUID productUuid) {
        return jdbc.query("""
                SELECT b.uuid, p.uuid AS product_uuid, p.product_code, p.part_no,
                       p.name AS product_name, pb.name AS brand_name, p.unit,
                       b.mrp, b.purchase_price AS purchase_rate, b.sales_percentage, b.last_supplier_name, b.last_purchase_date,
                       b.qty_received, b.qty_remaining, b.status, b.updated_at
                FROM inventory_mrp_batches b
                JOIN products p ON p.id = b.product_id
                LEFT JOIN product_brands pb ON pb.id = p.brand_id
                WHERE p.uuid = :productUuid
                ORDER BY
                    CASE b.status WHEN 'ACTIVE' THEN 0 WHEN 'INACTIVE' THEN 1 ELSE 2 END ASC,
                    b.last_purchase_date DESC NULLS LAST,
                    b.id DESC
                """, Map.of("productUuid", productUuid), (rs, rowNum) -> mapBatchResponse(rs));
    }

    @Override
    public int updateBatchRemainingQtyByUuid(UUID uuid, BigDecimal nextQty) {
        return jdbc.update("""
                UPDATE inventory_mrp_batches
                SET qty_remaining = :nextQty,
                    status = CASE
                        WHEN status = 'INACTIVE' THEN 'INACTIVE'
                        WHEN :nextQty <= 0 THEN 'EXHAUSTED'
                        ELSE 'ACTIVE'
                    END,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("nextQty", nextQty));
    }

    private static MrpBatchResponse mapBatchResponse(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp updatedTs = rs.getTimestamp("updated_at");
        Instant updatedAt = updatedTs != null ? updatedTs.toInstant() : null;
        return new MrpBatchResponse(
                rs.getObject("uuid", UUID.class),
                rs.getObject("product_uuid", UUID.class),
                rs.getString("product_code"),
                rs.getString("part_no"),
                rs.getString("product_name"),
                rs.getString("brand_name"),
                rs.getString("unit"),
                rs.getBigDecimal("mrp"),
                rs.getBigDecimal("purchase_rate"),
                rs.getBigDecimal("sales_percentage"),
                rs.getString("last_supplier_name"),
                rs.getObject("last_purchase_date", LocalDate.class),
                rs.getBigDecimal("qty_received"),
                rs.getBigDecimal("qty_remaining"),
                rs.getString("status"),
                updatedAt
        );
    }
}
