package com.autoparts.erp.inventory.repositoryimpl;

import com.autoparts.erp.inventory.dto.StockVelocityResponse;
import com.autoparts.erp.inventory.dto.StockVelocityResponse.MonthlySalesPoint;
import com.autoparts.erp.inventory.dto.StockVelocityResponse.ProcurementInsights;
import com.autoparts.erp.inventory.dto.StockVelocityResponse.ProductProcurementResponse;
import com.autoparts.erp.inventory.dto.StockVelocityResponse.ProductVelocityDetailResponse;
import com.autoparts.erp.inventory.dto.StockVelocityResponse.ProductVelocityItem;
import com.autoparts.erp.inventory.dto.StockVelocityResponse.PurchasePriceTrendPoint;
import com.autoparts.erp.inventory.dto.StockVelocityResponse.SupplierPriceComparison;
import com.autoparts.erp.inventory.dto.StockVelocityResponse.SupplierPurchaseHistoryItem;
import com.autoparts.erp.inventory.dto.StockVelocityResponse.VelocitySummary;
import com.autoparts.erp.inventory.enums.InventoryMovementType;
import com.autoparts.erp.inventory.enums.InventoryReferenceType;
import com.autoparts.erp.inventory.model.InventoryMovement;
import com.autoparts.erp.inventory.model.InventoryStock;
import com.autoparts.erp.inventory.repository.InventoryRepository;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import com.autoparts.erp.inventory.dto.VelocityThresholdSettings;
import com.autoparts.erp.inventory.dto.VelocityThresholdUpdateRequest;
import com.autoparts.erp.inventory.dto.InventorySummaryResponse;

@Repository
public class InventoryRepositoryImpl implements InventoryRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public InventoryRepositoryImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<InventoryStock> stockRowMapper =
            (rs, rowNum) -> mapStock(rs);

    private final RowMapper<InventoryStock> stockOverviewRowMapper =
            (rs, rowNum) -> mapStockOverview(rs);

    private InventoryStock mapStock(ResultSet rs)
            throws SQLException {

        return new InventoryStock(
                rs.getLong("product_id"),
                rs.getObject("product_uuid", UUID.class),
                rs.getString("product_code"),
                rs.getString("part_no"),
                rs.getString("product_name"),
                rs.getBigDecimal("quantity"),
                rs.getBigDecimal("minimum_stock"),
                rs.getString("unit")
        );
    }

    private InventoryStock mapStockOverview(ResultSet rs)
            throws SQLException {

        return new InventoryStock(
                rs.getLong("product_id"),
                rs.getObject("product_uuid", UUID.class),
                rs.getString("product_code"),
                rs.getString("part_no"),
                rs.getString("product_name"),
                rs.getBigDecimal("quantity"),
                rs.getBigDecimal("minimum_stock"),
                rs.getString("unit"),
                rs.getString("brand_name"),
                rs.getString("category_name"),
                rs.getLong("active_mrp_batch_count")
        );
    }

    private static final String STOCK_SELECT = """
            SELECT
                p.id AS product_id,
                p.uuid AS product_uuid,
                p.product_code,
                p.part_no,
                p.name AS product_name,
                p.qty AS quantity,
                p.minimum_stock,
                p.unit
            FROM products p
            WHERE p.active = TRUE
            """;

    private static final String STOCK_OVERVIEW_SELECT = """
            SELECT
                p.id AS product_id,
                p.uuid AS product_uuid,
                p.product_code,
                p.part_no,
                p.name AS product_name,
                p.qty AS quantity,
                p.minimum_stock,
                p.unit,
                pb.name AS brand_name,
                pc.name AS category_name,
                (
                    SELECT COUNT(*)
                    FROM inventory_mrp_batches mb
                    WHERE mb.product_id = p.id
                      AND mb.status = 'ACTIVE'
                      AND mb.qty_remaining > 0
                ) AS active_mrp_batch_count
            FROM products p
            LEFT JOIN product_brands pb ON pb.id = p.brand_id
            LEFT JOIN product_categories pc ON pc.id = p.category_id
            WHERE p.active = TRUE
            """;

    @Override
    public Optional<InventoryStock> findStockByUuid(UUID productUuid) {

        return jdbcTemplate.query(
                STOCK_OVERVIEW_SELECT + " AND p.uuid = :productUuid",
                new MapSqlParameterSource("productUuid", productUuid),
                stockOverviewRowMapper
        ).stream().findFirst();
    }

    @Override
    public Optional<InventoryStock> findStockById(Long productId) {

        return jdbcTemplate.query(
                STOCK_OVERVIEW_SELECT + " AND p.id = :productId",
                new MapSqlParameterSource("productId", productId),
                stockOverviewRowMapper
        ).stream().findFirst();
    }

    @Override
    public Optional<InventoryStock> findStockByUuidForUpdate(
            UUID productUuid
    ) {

        return jdbcTemplate.query(
                STOCK_SELECT + """
                         AND p.uuid = :productUuid
                         FOR UPDATE
                        """,
                new MapSqlParameterSource("productUuid", productUuid),
                stockRowMapper
        ).stream().findFirst();
    }

    @Override
    public Optional<InventoryStock> findStockByIdForUpdate(Long productId) {

        return jdbcTemplate.query(
                STOCK_SELECT + """
                         AND p.id = :productId
                         FOR UPDATE
                        """,
                new MapSqlParameterSource("productId", productId),
                stockRowMapper
        ).stream().findFirst();
    }

    private static final Map<String, String> INVENTORY_STOCK_SORT_ALLOWLIST = Map.of(
            "id", "p.id",
            "productName", "p.name",
            "productCode", "p.product_code",
            "partNo", "p.part_no",
            "quantity", "p.qty",
            "minimumStock", "p.minimum_stock"
    );

    @Override
    public List<InventoryStock> findAllStock() {

        return jdbcTemplate.query(
                STOCK_OVERVIEW_SELECT + " ORDER BY p.name ASC, p.id ASC LIMIT 501",
                new MapSqlParameterSource(),
                stockOverviewRowMapper
        );
    }

    @Override
    public List<InventoryStock> findStockPaged(
            int offset,
            int limit,
            String search,
            String sortBy,
            String sortDir
    ) {
        StringBuilder sql = new StringBuilder(STOCK_OVERVIEW_SELECT);
        MapSqlParameterSource params = new MapSqlParameterSource();

        applyStockSearch(sql, params, search);

        String sortColumn = INVENTORY_STOCK_SORT_ALLOWLIST.getOrDefault(sortBy, "p.name");
        String direction = "DESC".equalsIgnoreCase(sortDir) ? "DESC" : "ASC";
        sql.append(" ORDER BY ").append(sortColumn).append(" ").append(direction);
        if (!"p.id".equals(sortColumn)) {
            sql.append(", p.id ASC");
        }
        sql.append(" LIMIT :limit OFFSET :offset");

        params.addValue("limit", Math.max(1, Math.min(limit, 100)));
        params.addValue("offset", Math.max(0, offset));

        return jdbcTemplate.query(sql.toString(), params, stockOverviewRowMapper);
    }

    @Override
    public long countStockPaged(String search) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM products p WHERE p.active = TRUE ");
        MapSqlParameterSource params = new MapSqlParameterSource();

        applyStockSearch(sql, params, search);

        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count != null ? count : 0L;
    }

    @Override
    public List<InventoryStock> findLowStock() {

        return jdbcTemplate.query(
                STOCK_OVERVIEW_SELECT + """
                         AND p.qty <= p.minimum_stock
                         ORDER BY p.qty ASC, p.name ASC, p.id ASC
                         LIMIT 501
                        """,
                new MapSqlParameterSource(),
                stockOverviewRowMapper
        );
    }

    @Override
    public List<InventoryStock> findLowStockPaged(
            int offset,
            int limit,
            String search,
            String sortBy,
            String sortDir
    ) {
        StringBuilder sql = new StringBuilder(STOCK_OVERVIEW_SELECT).append(" AND p.qty <= p.minimum_stock ");
        MapSqlParameterSource params = new MapSqlParameterSource();

        applyStockSearch(sql, params, search);

        String sortColumn = INVENTORY_STOCK_SORT_ALLOWLIST.getOrDefault(sortBy, "p.qty");
        String direction = "DESC".equalsIgnoreCase(sortDir) ? "DESC" : "ASC";
        sql.append(" ORDER BY ").append(sortColumn).append(" ").append(direction);
        if (!"p.id".equals(sortColumn)) {
            sql.append(", p.id ASC");
        }
        sql.append(" LIMIT :limit OFFSET :offset");

        params.addValue("limit", Math.max(1, Math.min(limit, 100)));
        params.addValue("offset", Math.max(0, offset));

        return jdbcTemplate.query(sql.toString(), params, stockOverviewRowMapper);
    }

    @Override
    public long countLowStockPaged(String search) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM products p WHERE p.active = TRUE AND p.qty <= p.minimum_stock ");
        MapSqlParameterSource params = new MapSqlParameterSource();

        applyStockSearch(sql, params, search);

        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count != null ? count : 0L;
    }

    private void applyStockSearch(StringBuilder sql, MapSqlParameterSource params, String search) {
        if (search != null && !search.isBlank()) {
            sql.append("""
                 AND (
                     LOWER(p.name) LIKE :searchPattern
                     OR LOWER(COALESCE(p.part_no, '')) LIKE :searchPattern
                     OR LOWER(p.product_code) LIKE :searchPattern
                     OR p.barcode = :exactSearch
                     OR EXISTS (
                         SELECT 1 FROM product_brands b
                         WHERE b.id = p.brand_id
                           AND LOWER(b.name) LIKE :searchPattern
                     )
                 )
            """);
            String trimmed = search.trim();
            params.addValue("searchPattern", "%" + trimmed.toLowerCase(java.util.Locale.ROOT) + "%");
            params.addValue("exactSearch", trimmed);
        }
    }

    @Override
    public Long createAdjustment(
            UUID uuid,
            String reason,
            String notes
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("reason", reason)
                .addValue("notes", notes);

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO inventory_adjustments (
                    uuid,
                    reason,
                    notes
                )
                VALUES (:uuid, :reason, :notes)
                RETURNING id
                """,
                params,
                Long.class
        );
    }

    @Override
    public void updateProductQuantity(
            Long productId,
            BigDecimal quantity
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("quantity", quantity)
                .addValue("productId", productId);

        int updated = jdbcTemplate.update(
                """
                UPDATE products
                SET qty = :quantity,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :productId
                  AND active = TRUE
                """,
                params
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Product quantity could not be updated"
            );
        }
    }

    @Override
    public void createMovement(
            UUID uuid,
            Long productId,
            InventoryMovementType movementType,
            InventoryReferenceType referenceType,
            Long referenceId,
            BigDecimal quantityChange,
            BigDecimal quantityBefore,
            BigDecimal quantityAfter,
            String notes
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("productId", productId)
                .addValue("movementType", movementType.name())
                .addValue("referenceType", referenceType.name())
                .addValue("referenceId", referenceId)
                .addValue("quantityChange", quantityChange)
                .addValue("quantityBefore", quantityBefore)
                .addValue("quantityAfter", quantityAfter)
                .addValue("notes", notes);

        jdbcTemplate.update(
                """
                INSERT INTO inventory_movements (
                    uuid,
                    product_id,
                    movement_type,
                    reference_type,
                    reference_id,
                    quantity_change,
                    quantity_before,
                    quantity_after,
                    notes
                )
                VALUES (
                    :uuid,
                    :productId,
                    :movementType,
                    :referenceType,
                    :referenceId,
                    :quantityChange,
                    :quantityBefore,
                    :quantityAfter,
                    :notes
                )
                """,
                params
        );
    }

    private final RowMapper<InventoryMovement> movementRowMapper =
            (rs, rowNum) -> mapMovement(rs);

    private InventoryMovement mapMovement(ResultSet rs)
            throws SQLException {

        return new InventoryMovement(
                rs.getObject("movement_uuid", UUID.class),
                rs.getLong("product_id"),
                rs.getObject("product_uuid", UUID.class),
                rs.getString("product_code"),
                rs.getString("product_name"),
                InventoryMovementType.valueOf(
                        rs.getString("movement_type")
                ),
                InventoryReferenceType.valueOf(
                        rs.getString("reference_type")
                ),
                rs.getLong("reference_id"),
                rs.getBigDecimal("quantity_change"),
                rs.getBigDecimal("quantity_before"),
                rs.getBigDecimal("quantity_after"),
                rs.getString("notes"),
                rs.getObject("created_at", OffsetDateTime.class)
        );
    }

    private static final String MOVEMENT_SELECT = """
            SELECT
                im.uuid AS movement_uuid,
                im.product_id,
                p.uuid AS product_uuid,
                p.product_code,
                p.name AS product_name,
                im.movement_type,
                im.reference_type,
                im.reference_id,
                im.quantity_change,
                im.quantity_before,
                im.quantity_after,
                im.notes,
                im.created_at
            FROM inventory_movements im
            JOIN products p ON p.id = im.product_id
            WHERE (CAST(:productUuid AS UUID) IS NULL OR p.uuid = CAST(:productUuid AS UUID))
              AND (
                    CAST(:movementType AS VARCHAR) IS NULL
                    OR im.movement_type = CAST(:movementType AS VARCHAR)
                  )
              AND (
                    CAST(:fromDate AS DATE) IS NULL
                    OR im.created_at >= CAST(:fromDate AS DATE)
                  )
              AND (
                    CAST(:toDate AS DATE) IS NULL
                    OR im.created_at < CAST(:toDate AS DATE) + INTERVAL '1 day'
                  )
            """;

    @Override
    public List<InventoryMovement> findMovements(
            UUID productUuid,
            InventoryMovementType movementType,
            LocalDate fromDate,
            LocalDate toDate,
            String search,
            int limit,
            int offset
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("productUuid", productUuid)
                .addValue("movementType", movementType == null ? null : movementType.name())
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("search", search == null || search.isBlank() ? null : "%" + search.trim() + "%")
                .addValue("limit", limit)
                .addValue("offset", offset);

        return jdbcTemplate.query(
                MOVEMENT_SELECT + """
                        AND (
                            CAST(:search AS VARCHAR) IS NULL
                            OR p.product_code ILIKE CAST(:search AS VARCHAR)
                            OR p.part_no ILIKE CAST(:search AS VARCHAR)
                            OR p.name ILIKE CAST(:search AS VARCHAR)
                            OR COALESCE(im.notes, '') ILIKE CAST(:search AS VARCHAR)
                        )
                        ORDER BY im.created_at DESC, im.id DESC
                        LIMIT :limit OFFSET :offset
                        """,
                params,
                movementRowMapper
        );
    }

    @Override
    public long countMovements(
            UUID productUuid,
            InventoryMovementType movementType,
            LocalDate fromDate,
            LocalDate toDate,
            String search
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("productUuid", productUuid)
                .addValue("movementType", movementType == null ? null : movementType.name())
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("search", search == null || search.isBlank() ? null : "%" + search.trim() + "%");

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM inventory_movements im
                JOIN products p ON p.id = im.product_id
                WHERE (CAST(:productUuid AS UUID) IS NULL OR p.uuid = CAST(:productUuid AS UUID))
                  AND (
                        CAST(:movementType AS VARCHAR) IS NULL
                        OR im.movement_type = CAST(:movementType AS VARCHAR)
                      )
                  AND (
                        CAST(:fromDate AS DATE) IS NULL
                        OR im.created_at >= CAST(:fromDate AS DATE)
                      )
                  AND (
                        CAST(:toDate AS DATE) IS NULL
                        OR im.created_at < CAST(:toDate AS DATE) + INTERVAL '1 day'
                      )
                  AND (
                        CAST(:search AS VARCHAR) IS NULL
                        OR p.product_code ILIKE CAST(:search AS VARCHAR)
                        OR p.part_no ILIKE CAST(:search AS VARCHAR)
                        OR p.name ILIKE CAST(:search AS VARCHAR)
                        OR COALESCE(im.notes, '') ILIKE CAST(:search AS VARCHAR)
                      )
                """,
                params,
                Long.class
        );

        return count == null ? 0L : count;
    }

    @Override
    public InventorySummaryResponse getInventorySummary() {
        String sql = """
            SELECT
                COUNT(*) AS total_active,
                COUNT(*) FILTER (WHERE p.qty > p.minimum_stock) AS in_stock,
                COUNT(*) FILTER (WHERE p.qty > 0 AND p.qty <= p.minimum_stock) AS low_stock,
                COUNT(*) FILTER (WHERE p.qty <= 0) AS out_of_stock,
                COALESCE(SUM(
                    CASE
                        WHEN COALESCE(mb.has_active_batch, FALSE) THEN mb.batch_purchase_value
                        ELSE GREATEST(p.qty, 0) * COALESCE(p.purchase_price, 0)
                    END
                ), 0) AS total_purchase_value
            FROM products p
            LEFT JOIN (
                SELECT
                    b.product_id,
                    TRUE AS has_active_batch,
                    COALESCE(SUM(GREATEST(b.qty_remaining, 0) * COALESCE(b.purchase_price, p2.purchase_price, 0)), 0) AS batch_purchase_value
                FROM inventory_mrp_batches b
                JOIN products p2 ON p2.id = b.product_id
                WHERE b.status = 'ACTIVE'
                  AND b.qty_remaining > 0
                GROUP BY b.product_id
            ) mb ON mb.product_id = p.id
            WHERE p.active = TRUE
            """;
        return jdbcTemplate.queryForObject(sql, new MapSqlParameterSource(), (rs, rowNum) ->
            new InventorySummaryResponse(
                rs.getLong("total_active"),
                rs.getLong("in_stock"),
                rs.getLong("low_stock"),
                rs.getLong("out_of_stock"),
                rs.getBigDecimal("total_purchase_value")
            )
        );
    }

    @Override
    public List<InventoryStock> findStockPaged(
            int offset,
            int limit,
            String search,
            String stockStatus,
            String sortBy,
            String sortDir
    ) {
        StringBuilder sql = new StringBuilder(STOCK_OVERVIEW_SELECT);
        MapSqlParameterSource params = new MapSqlParameterSource();

        applyStockSearch(sql, params, search);
        applyStockStatusFilter(sql, stockStatus);

        String sortColumn = INVENTORY_STOCK_SORT_ALLOWLIST.getOrDefault(sortBy, "p.name");
        String direction = "DESC".equalsIgnoreCase(sortDir) ? "DESC" : "ASC";
        sql.append(" ORDER BY ").append(sortColumn).append(" ").append(direction);
        if (!"p.id".equals(sortColumn)) {
            sql.append(", p.id ASC");
        }
        sql.append(" LIMIT :limit OFFSET :offset");

        params.addValue("limit", Math.max(1, Math.min(limit, 100)));
        params.addValue("offset", Math.max(0, offset));

        return jdbcTemplate.query(sql.toString(), params, stockOverviewRowMapper);
    }

    @Override
    public long countStockPaged(String search, String stockStatus) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM products p WHERE p.active = TRUE ");
        MapSqlParameterSource params = new MapSqlParameterSource();

        applyStockSearch(sql, params, search);
        applyStockStatusFilter(sql, stockStatus);

        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count != null ? count : 0L;
    }

    private void applyStockStatusFilter(StringBuilder sql, String stockStatus) {
        if (stockStatus == null || stockStatus.isBlank() || "ALL".equalsIgnoreCase(stockStatus)) {
            return;
        }
        String normalized = stockStatus.trim().toUpperCase();
        switch (normalized) {
            case "IN_STOCK" -> sql.append(" AND p.qty > p.minimum_stock ");
            case "LOW_STOCK" -> sql.append(" AND p.qty > 0 AND p.qty <= p.minimum_stock ");
            case "OUT_OF_STOCK" -> sql.append(" AND p.qty <= 0 ");
            default -> { }
        }
    }

    @Override
    public Optional<InventoryMovement> findMovementByUuid(UUID movementUuid) {
        String sql = """
            SELECT
                im.uuid AS movement_uuid,
                im.product_id,
                p.uuid AS product_uuid,
                p.product_code,
                p.name AS product_name,
                im.movement_type,
                im.reference_type,
                im.reference_id,
                im.quantity_change,
                im.quantity_before,
                im.quantity_after,
                im.notes,
                im.created_at
            FROM inventory_movements im
            JOIN products p ON p.id = im.product_id
            WHERE im.uuid = :movementUuid
            """;
        return jdbcTemplate.query(sql, new MapSqlParameterSource("movementUuid", movementUuid), movementRowMapper)
                .stream().findFirst();
    }

    @Override
    public void addQuarantineOrScrapQuantity(Long productId, BigDecimal quantity, boolean scrap) {
        String col = scrap ? "scrap_qty" : "quarantine_qty";
        String sql = "UPDATE products SET " + col + " = " + col + " + :qty, updated_at = CURRENT_TIMESTAMP WHERE id = :productId";
        jdbcTemplate.update(sql, new MapSqlParameterSource().addValue("qty", quantity).addValue("productId", productId));
    }

    @Override
    public com.autoparts.erp.inventory.dto.VelocityThresholdSettings getVelocityThresholdSettings() {
        return jdbcTemplate.queryForObject("""
                SELECT fast_daily_demand_threshold, fast_minimum_units, fast_selling_days,
                       medium_daily_demand_threshold, medium_minimum_units, medium_selling_days, updated_at
                FROM stock_velocity_threshold_settings WHERE id = 1
                """, new MapSqlParameterSource(), (rs, row) -> new com.autoparts.erp.inventory.dto.VelocityThresholdSettings(
                rs.getBigDecimal("fast_daily_demand_threshold"), rs.getInt("fast_minimum_units"),
                rs.getInt("fast_selling_days"), rs.getBigDecimal("medium_daily_demand_threshold"),
                rs.getInt("medium_minimum_units"), rs.getInt("medium_selling_days"),
                rs.getObject("updated_at", OffsetDateTime.class)));
    }

    @Override
    public VelocityThresholdSettings updateVelocityThresholdSettings(
            VelocityThresholdUpdateRequest request) {
        jdbcTemplate.update("""
                UPDATE stock_velocity_threshold_settings SET
                  fast_daily_demand_threshold=:fd, fast_minimum_units=:fu, fast_selling_days=:fs,
                  medium_daily_demand_threshold=:md, medium_minimum_units=:mu, medium_selling_days=:ms,
                  updated_at=CURRENT_TIMESTAMP WHERE id=1
                """, new MapSqlParameterSource()
                .addValue("fd", request.fastDailyDemandThreshold()).addValue("fu", request.fastMinimumUnits())
                .addValue("fs", request.fastSellingDays()).addValue("md", request.mediumDailyDemandThreshold())
                .addValue("mu", request.mediumMinimumUnits()).addValue("ms", request.mediumSellingDays()));
        return getVelocityThresholdSettings();
    }

    private static String classificationRules(com.autoparts.erp.inventory.dto.VelocityThresholdSettings t) {
        return "Fast Moving: avg daily demand >= " + t.fastDailyDemandThreshold().stripTrailingZeros().toPlainString()
                + " or (>= " + t.fastMinimumUnits() + " units across >= " + t.fastSellingDays() + "/period-scaled selling days); "
                + "Medium Moving: avg daily demand >= " + t.mediumDailyDemandThreshold().stripTrailingZeros().toPlainString()
                + " or (>= " + t.mediumMinimumUnits() + " units across >= " + t.mediumSellingDays() + "/period-scaled selling days); "
                + "Slow Moving: > 0 net units sold below Medium threshold; "
                + "New Product: 0 net sales and added within period/last 30 days; "
                + "Non Moving: 0 net sales on established products.";
    }

    private String velocityBaseCte(boolean singleProduct) {
        String productFilter = singleProduct
                ? "WHERE p.uuid = :productUuid"
                : """
                  WHERE (CAST(:active AS BOOLEAN) IS NULL OR p.active = :active)
                    AND (CAST(:categoryUuid AS UUID) IS NULL OR pc.uuid = :categoryUuid)
                    AND (CAST(:brandUuid AS UUID) IS NULL OR pb.uuid = :brandUuid)
                    AND (
                        CAST(:search AS VARCHAR) IS NULL
                        OR LOWER(p.name) LIKE LOWER(CONCAT('%', CAST(:search AS VARCHAR), '%'))
                        OR LOWER(p.product_code) LIKE LOWER(CONCAT('%', CAST(:search AS VARCHAR), '%'))
                        OR LOWER(p.part_no) LIKE LOWER(CONCAT('%', CAST(:search AS VARCHAR), '%'))
                        OR LOWER(COALESCE(p.barcode, '')) LIKE LOWER(CONCAT('%', CAST(:search AS VARCHAR), '%'))
                    )
                  """;

        return """
            WITH curr_sales AS (
                SELECT sp.product_id,
                       COALESCE(SUM(sp.quantity), 0) AS sold_qty,
                       COALESCE(SUM(sp.taxable_amount), 0) AS sold_rev,
                       COUNT(DISTINCT s.sale_date) AS days_with_sales,
                       MAX(s.sale_date) AS last_sale_date
                FROM sales_products sp
                JOIN sales s ON s.id = sp.sale_id
                WHERE s.status = 'COMPLETED'
                  AND s.sale_date BETWEEN :fromDate AND :toDate
                GROUP BY sp.product_id
            ),
            curr_returns AS (
                SELECT srp.product_id,
                       COALESCE(SUM(srp.quantity), 0) AS ret_qty,
                       COALESCE(SUM(srp.taxable_amount), 0) AS ret_rev
                FROM sales_return_products srp
                JOIN sales_returns sr ON sr.id = srp.sales_return_id
                JOIN sales s ON s.id = sr.sale_id
                WHERE sr.status IN ('ACCEPTED', 'PARTIALLY_REFUNDED', 'REFUNDED')
                  AND s.status = 'COMPLETED'
                  AND sr.return_date >= :fromTimestamp
                  AND sr.return_date < :toTimestamp
                GROUP BY srp.product_id
            ),
            prev_sales AS (
                SELECT sp.product_id,
                       COALESCE(SUM(sp.quantity), 0) AS sold_qty
                FROM sales_products sp
                JOIN sales s ON s.id = sp.sale_id
                WHERE s.status = 'COMPLETED'
                  AND s.sale_date BETWEEN :prevFromDate AND :prevToDate
                GROUP BY sp.product_id
            ),
            prev_returns AS (
                SELECT srp.product_id,
                       COALESCE(SUM(srp.quantity), 0) AS ret_qty
                FROM sales_return_products srp
                JOIN sales_returns sr ON sr.id = srp.sales_return_id
                JOIN sales s ON s.id = sr.sale_id
                WHERE sr.status IN ('ACCEPTED', 'PARTIALLY_REFUNDED', 'REFUNDED')
                  AND s.status = 'COMPLETED'
                  AND sr.return_date >= :prevFromTimestamp
                  AND sr.return_date < :prevToTimestamp
                GROUP BY srp.product_id
            ),
            period_movements AS (
                SELECT im.product_id,
                       COALESCE(SUM(CASE WHEN im.movement_type = 'PURCHASE_RECEIPT' THEN im.quantity_change ELSE 0 END), 0) AS purchase_receipts,
                       COALESCE(SUM(CASE WHEN im.movement_type = 'SALE' THEN ABS(im.quantity_change) ELSE 0 END), 0) AS sales_deductions,
                       COALESCE(SUM(CASE WHEN im.movement_type IN ('SALES_RETURN', 'SALES_CANCELLATION') THEN im.quantity_change ELSE 0 END), 0) AS sales_returns,
                       COALESCE(SUM(CASE WHEN im.movement_type = 'PURCHASE_RETURN' THEN ABS(im.quantity_change) ELSE 0 END), 0) AS purchase_returns,
                       COALESCE(SUM(CASE WHEN im.movement_type IN ('ADJUSTMENT', 'RECONCILIATION') AND im.quantity_change > 0 THEN im.quantity_change ELSE 0 END), 0) AS positive_adjustments,
                       COALESCE(SUM(CASE WHEN im.movement_type IN ('ADJUSTMENT', 'RECONCILIATION') AND im.quantity_change < 0 THEN ABS(im.quantity_change) ELSE 0 END), 0) AS negative_adjustments
                FROM inventory_movements im
                WHERE im.created_at >= :fromTimestamp
                  AND im.created_at < :toTimestamp
                GROUP BY im.product_id
            ),
            future_movements AS (
                SELECT im.product_id,
                       COALESCE(SUM(im.quantity_change), 0) AS net_change_after_to
                FROM inventory_movements im
                WHERE im.created_at >= :toTimestamp
                GROUP BY im.product_id
            ),
            incoming_stock AS (
                -- Purchases only have DRAFT, RECEIVED, CANCELLED in this ERP; DRAFT is unconfirmed and not counted as confirmed incoming stock.
                SELECT pp.product_id,
                       0::numeric AS incoming_qty
                FROM purchase_products pp
                WHERE FALSE
                GROUP BY pp.product_id
            ),
            supplier_counts AS (
                -- Lifetime count of distinct suppliers with RECEIVED purchases (excludes DRAFT/CANCELLED; returns do not erase history)
                SELECT pp.product_id,
                       COUNT(DISTINCT pu.supplier_id)::bigint AS supplier_count
                FROM purchase_products pp
                JOIN purchases pu ON pu.id = pp.purchase_id
                WHERE pu.status = 'RECEIVED'
                GROUP BY pp.product_id
            ),
            base AS (
                SELECT
                    p.id AS product_id,
                    p.uuid AS product_uuid,
                    p.product_code,
                    p.part_no,
                    p.barcode,
                    p.name AS product_name,
                    pc.uuid AS category_uuid,
                    pc.name AS category_name,
                    pb.uuid AS brand_uuid,
                    pb.name AS brand_name,
                    p.unit,
                    p.active,
                    p.selling_price,
                    p.purchase_price,
                    CASE
                        WHEN CAST(:toDate AS date) < CAST(CURRENT_TIMESTAMP AT TIME ZONE :businessTimeZone AS date)
                            THEN ROUND(p.qty - COALESCE(fm.net_change_after_to, 0), 3)
                        ELSE p.qty
                    END AS available_stock,
                    p.minimum_stock,
                    GREATEST(0, COALESCE(cs.sold_qty, 0) - COALESCE(cr.ret_qty, 0)) AS units_sold,
                    COALESCE(cs.sold_rev, 0) - COALESCE(cr.ret_rev, 0) AS sales_revenue,
                    COALESCE(cs.days_with_sales, 0)::bigint AS days_with_sales,
                    GREATEST(0, COALESCE(ps.sold_qty, 0) - COALESCE(pr.ret_qty, 0)) AS previous_units_sold,
                    COALESCE(pm.purchase_receipts, 0) AS purchase_receipts,
                    COALESCE(pm.sales_deductions, 0) AS sales_deductions,
                    COALESCE(pm.sales_returns, 0) AS sales_returns,
                    COALESCE(pm.purchase_returns, 0) AS purchase_returns,
                    COALESCE(pm.positive_adjustments, 0) AS positive_adjustments,
                    COALESCE(pm.negative_adjustments, 0) AS negative_adjustments,
                    COALESCE(inc.incoming_qty, 0) AS confirmed_incoming_stock,
                    cs.last_sale_date,
                    CAST(p.created_at AT TIME ZONE :businessTimeZone AS date) AS created_date,
                    ls.supplier_uuid AS preferred_supplier_uuid,
                    ls.supplier_name AS preferred_supplier_name,
                    ls.lead_time_days AS supplier_lead_time_days,
                    COALESCE(sc.supplier_count, 0)::bigint AS supplier_count
                FROM products p
                LEFT JOIN product_categories pc ON pc.id = p.category_id
                LEFT JOIN product_brands pb ON pb.id = p.brand_id
                LEFT JOIN curr_sales cs ON cs.product_id = p.id
                LEFT JOIN curr_returns cr ON cr.product_id = p.id
                LEFT JOIN prev_sales ps ON ps.product_id = p.id
                LEFT JOIN prev_returns pr ON pr.product_id = p.id
                LEFT JOIN period_movements pm ON pm.product_id = p.id
                LEFT JOIN future_movements fm ON fm.product_id = p.id
                LEFT JOIN incoming_stock inc ON inc.product_id = p.id
                LEFT JOIN supplier_counts sc ON sc.product_id = p.id
                LEFT JOIN LATERAL (
                    SELECT s2.uuid AS supplier_uuid, s2.supplier_name, s2.lead_time_days
                    FROM purchase_products pp2
                    JOIN purchases pu2 ON pu2.id = pp2.purchase_id
                    JOIN suppliers s2 ON s2.id = pu2.supplier_id
                    WHERE pp2.product_id = p.id
                      AND pu2.status = 'RECEIVED'
                    ORDER BY pu2.received_at DESC NULLS LAST, pu2.id DESC
                    LIMIT 1
                ) ls ON TRUE
                """ + productFilter + """
            ),
            metrics AS (
                SELECT
                    b.*,
                    ROUND(b.units_sold / :periodDays, 3) AS average_daily_demand,
                    (b.units_sold - b.previous_units_sold) AS demand_difference,
                    CASE
                        WHEN b.previous_units_sold > 0
                            THEN ROUND(((b.units_sold - b.previous_units_sold) / b.previous_units_sold) * 100, 2)
                        ELSE NULL
                    END AS demand_growth_percent,
                    CASE
                        WHEN b.previous_units_sold = 0 AND b.units_sold > 0 THEN 'NEW_DEMAND'
                        WHEN b.previous_units_sold = 0 AND b.units_sold = 0 THEN 'NO_DEMAND'
                        WHEN ((b.units_sold - b.previous_units_sold) / b.previous_units_sold) * 100 >= 10 THEN 'INCREASING'
                        WHEN ((b.units_sold - b.previous_units_sold) / b.previous_units_sold) * 100 <= -10 THEN 'DECLINING'
                        ELSE 'STABLE'
                    END AS demand_direction,
                    CASE
                        WHEN b.units_sold <= 0 THEN NULL
                        WHEN b.available_stock <= 0 THEN 0
                        ELSE ROUND(b.available_stock / NULLIF(b.units_sold / :periodDays, 0), 1)
                    END AS days_of_stock_cover,
                    CASE
                        WHEN b.units_sold > 0 AND (
                            (b.units_sold / :periodDays) >= :fastDailyDemandThreshold
                            OR (b.units_sold >= :fastMinimumUnits AND b.days_with_sales >= GREATEST(1, CEIL(:periodDays * :fastSellingDays / 30)::bigint))
                        ) THEN 'FAST_MOVING'
                        WHEN b.units_sold > 0 AND (
                            (b.units_sold / :periodDays) >= :mediumDailyDemandThreshold
                            OR (b.units_sold >= :mediumMinimumUnits AND b.days_with_sales >= GREATEST(1, CEIL(:periodDays * :mediumSellingDays / 30)::bigint))
                        ) THEN 'MEDIUM_MOVING'
                        WHEN b.units_sold > 0 THEN 'SLOW_MOVING'
                        WHEN b.created_date >= GREATEST(CAST(:fromDate AS date), (CAST(:toDate AS date) - 29)) THEN 'NEW_PRODUCT'
                        ELSE 'NON_MOVING'
                    END AS movement_type,
                    b.minimum_stock AS safety_stock,
                    CASE
                        WHEN b.supplier_lead_time_days IS NULL THEN NULL
                        ELSE ROUND((b.units_sold / :periodDays) * b.supplier_lead_time_days
                                   + b.minimum_stock, 3)
                    END AS reorder_point,
                    GREATEST(
                        0,
                        GREATEST(b.minimum_stock * 2,
                                 ROUND((b.units_sold / :periodDays) * 30 + b.minimum_stock, 3))
                        - b.available_stock
                        - b.confirmed_incoming_stock
                    ) AS suggested_purchase_quantity
                FROM base b
            ),
            classified AS (
                SELECT
                    m.*,
                    CASE
                        WHEN m.days_of_stock_cover IS NOT NULL
                            THEN (CAST(:toDate AS date) + LEAST(3650, FLOOR(m.days_of_stock_cover)::int))
                        ELSE NULL
                    END AS estimated_stock_out_date,
                    CASE
                        WHEN m.available_stock <= 0 THEN 'OUT_OF_STOCK'
                        WHEN (m.minimum_stock > 0 AND m.available_stock <= m.minimum_stock * 0.5)
                             OR (m.days_of_stock_cover IS NOT NULL AND m.days_of_stock_cover <= 7) THEN 'CRITICAL'
                        WHEN m.available_stock <= m.minimum_stock
                             OR (m.days_of_stock_cover IS NOT NULL AND m.days_of_stock_cover <= 14) THEN 'LOW'
                        WHEN m.minimum_stock > 0 AND m.available_stock > m.minimum_stock * 3
                             AND (m.days_of_stock_cover IS NULL OR m.days_of_stock_cover > 90) THEN 'EXCESS'
                        ELSE 'HEALTHY'
                    END AS stock_status,
                    (
                        m.available_stock <= 0
                        OR m.available_stock <= m.minimum_stock
                        OR (m.reorder_point IS NOT NULL
                            AND (m.available_stock + m.confirmed_incoming_stock) <= m.reorder_point)
                        OR (m.days_of_stock_cover IS NOT NULL AND m.days_of_stock_cover <= 14)
                    ) AS reorder_required
                FROM metrics m
            )
            """;
    }

    private final RowMapper<ProductVelocityItem> velocityItemMapper = (rs, rowNum) -> new ProductVelocityItem(
            rs.getObject("product_uuid", UUID.class),
            rs.getString("product_code"),
            rs.getString("part_no"),
            rs.getString("barcode"),
            rs.getString("product_name"),
            rs.getObject("category_uuid", UUID.class),
            rs.getString("category_name"),
            rs.getObject("brand_uuid", UUID.class),
            rs.getString("brand_name"),
            rs.getString("unit"),
            rs.getBoolean("active"),
            rs.getBigDecimal("selling_price"),
            rs.getBigDecimal("purchase_price"),
            rs.getBigDecimal("available_stock"),
            rs.getBigDecimal("minimum_stock"),
            rs.getBigDecimal("units_sold"),
            rs.getBigDecimal("sales_revenue"),
            rs.getBigDecimal("average_daily_demand"),
            rs.getLong("days_with_sales"),
            rs.getBigDecimal("previous_units_sold"),
            rs.getBigDecimal("demand_difference"),
            rs.getBigDecimal("demand_growth_percent"),
            rs.getString("demand_direction"),
            rs.getBigDecimal("days_of_stock_cover"),
            rs.getObject("estimated_stock_out_date", LocalDate.class),
            rs.getString("movement_type"),
            rs.getString("stock_status"),
            rs.getBoolean("reorder_required"),
            (Integer) rs.getObject("supplier_lead_time_days"),
            rs.getBigDecimal("safety_stock"),
            rs.getBigDecimal("reorder_point"),
            rs.getBigDecimal("confirmed_incoming_stock"),
            rs.getBigDecimal("suggested_purchase_quantity"),
            rs.getObject("preferred_supplier_uuid", UUID.class),
            rs.getString("preferred_supplier_name"),
            rs.getLong("supplier_count"),
            rs.getBigDecimal("purchase_receipts"),
            rs.getBigDecimal("sales_deductions"),
            rs.getBigDecimal("sales_returns"),
            rs.getBigDecimal("purchase_returns"),
            rs.getBigDecimal("positive_adjustments"),
            rs.getBigDecimal("negative_adjustments"),
            rs.getObject("last_sale_date", LocalDate.class),
            rs.getObject("created_date", LocalDate.class)
    );

    @Override
    public StockVelocityResponse getStockVelocity(
            LocalDate fromDate,
            LocalDate toDate,
            OffsetDateTime fromTimestamp,
            OffsetDateTime toTimestamp,
            LocalDate prevFromDate,
            LocalDate prevToDate,
            OffsetDateTime prevFromTimestamp,
            OffsetDateTime prevToTimestamp,
            long periodDays,
            String businessTimeZone,
            String search,
            UUID categoryUuid,
            UUID brandUuid,
            Boolean active,
            String stockStatus,
            String movementType,
            String sortBy,
            int page,
            int size,
            boolean exportAll
    ) {
        var thresholds = getVelocityThresholdSettings();
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("fromTimestamp", fromTimestamp)
                .addValue("toTimestamp", toTimestamp)
                .addValue("prevFromDate", prevFromDate)
                .addValue("prevToDate", prevToDate)
                .addValue("prevFromTimestamp", prevFromTimestamp)
                .addValue("prevToTimestamp", prevToTimestamp)
                .addValue("periodDays", BigDecimal.valueOf(periodDays))
                .addValue("fastDailyDemandThreshold", thresholds.fastDailyDemandThreshold())
                .addValue("fastMinimumUnits", thresholds.fastMinimumUnits())
                .addValue("fastSellingDays", thresholds.fastSellingDays())
                .addValue("mediumDailyDemandThreshold", thresholds.mediumDailyDemandThreshold())
                .addValue("mediumMinimumUnits", thresholds.mediumMinimumUnits())
                .addValue("mediumSellingDays", thresholds.mediumSellingDays())
                .addValue("businessTimeZone", businessTimeZone)
                .addValue("search", search)
                .addValue("categoryUuid", categoryUuid)
                .addValue("brandUuid", brandUuid)
                .addValue("active", active)
                .addValue("stockStatus", stockStatus != null && !stockStatus.isBlank() ? stockStatus.trim() : null)
                .addValue("movementType", movementType != null && !movementType.isBlank() ? movementType.trim() : null)
                .addValue("limit", size)
                .addValue("offset", page * size);

        String cte = velocityBaseCte(false);

        String summarySql = cte + """
            SELECT
                COUNT(*) AS total_products,
                COALESCE(SUM(units_sold), 0) AS total_units_sold,
                COALESCE(SUM(sales_revenue), 0) AS total_sales_revenue,
                COUNT(*) FILTER (WHERE movement_type = 'FAST_MOVING') AS fast_count,
                COUNT(*) FILTER (WHERE movement_type = 'MEDIUM_MOVING') AS medium_count,
                COUNT(*) FILTER (WHERE movement_type = 'SLOW_MOVING') AS slow_count,
                COUNT(*) FILTER (WHERE movement_type = 'NON_MOVING') AS non_moving_count,
                COUNT(*) FILTER (WHERE movement_type = 'NEW_PRODUCT') AS new_product_count,
                COUNT(*) FILTER (WHERE stock_status IN ('LOW', 'CRITICAL')) AS low_stock_count,
                COUNT(*) FILTER (WHERE stock_status = 'OUT_OF_STOCK') AS out_of_stock_count,
                COUNT(*) FILTER (WHERE reorder_required = TRUE) AS reorder_count
            FROM classified
            """;

        VelocitySummary summary = jdbcTemplate.queryForObject(summarySql, params, (rs, rowNum) -> new VelocitySummary(
                rs.getLong("total_products"),
                rs.getBigDecimal("total_units_sold"),
                rs.getBigDecimal("total_sales_revenue"),
                rs.getLong("fast_count"),
                rs.getLong("medium_count"),
                rs.getLong("slow_count"),
                rs.getLong("non_moving_count"),
                rs.getLong("new_product_count"),
                rs.getLong("low_stock_count"),
                rs.getLong("out_of_stock_count"),
                rs.getLong("reorder_count")
        ));

        String filterWhere = """
            WHERE (CAST(:movementType AS VARCHAR) IS NULL OR movement_type = :movementType)
              AND (
                  CAST(:stockStatus AS VARCHAR) IS NULL
                  OR (:stockStatus = 'LOW_AND_OUT' AND stock_status IN ('LOW', 'CRITICAL', 'OUT_OF_STOCK'))
                  OR (:stockStatus = 'REORDER_REQUIRED' AND reorder_required = TRUE)
                  OR (:stockStatus NOT IN ('LOW_AND_OUT', 'REORDER_REQUIRED') AND stock_status = :stockStatus)
              )
            """;

        String orderClause = switch (sortBy == null ? "unitsSoldDesc" : sortBy) {
            case "unitsSoldAsc" -> "ORDER BY units_sold ASC, product_name ASC";
            case "revenueDesc" -> "ORDER BY sales_revenue DESC, units_sold DESC, product_name ASC";
            case "dailyDemandDesc" -> "ORDER BY average_daily_demand DESC, product_name ASC";
            case "stockCoverAsc" -> "ORDER BY days_of_stock_cover ASC NULLS LAST, available_stock ASC, product_name ASC";
            case "stockCoverDesc" -> "ORDER BY days_of_stock_cover DESC NULLS LAST, available_stock DESC, product_name ASC";
            case "growthDesc" -> "ORDER BY demand_growth_percent DESC NULLS LAST, demand_difference DESC, product_name ASC";
            case "growthAsc" -> "ORDER BY demand_growth_percent ASC NULLS LAST, demand_difference ASC, product_name ASC";
            case "supplierCountDesc" -> "ORDER BY supplier_count DESC, units_sold DESC, product_name ASC";
            case "supplierCountAsc" -> "ORDER BY supplier_count ASC, units_sold DESC, product_name ASC";
            default -> "ORDER BY units_sold DESC, sales_revenue DESC, product_name ASC";
        };

        String countSql = cte + " SELECT COUNT(*) FROM classified " + filterWhere;
        Long totalElementsObj = jdbcTemplate.queryForObject(countSql, params, Long.class);
        long totalElements = totalElementsObj != null ? totalElementsObj : 0L;

        String dataSql = cte + " SELECT * FROM classified " + filterWhere + " " + orderClause
                + (exportAll ? "" : " LIMIT :limit OFFSET :offset");
        List<ProductVelocityItem> items = jdbcTemplate.query(dataSql, params, velocityItemMapper);

        int totalPages = exportAll ? 1 : (totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size));

        return new StockVelocityResponse(
                fromDate,
                toDate,
                prevFromDate,
                prevToDate,
                periodDays,
                OffsetDateTime.now(),
                classificationRules(getVelocityThresholdSettings()),
                summary,
                items,
                page,
                size,
                totalElements,
                totalPages
        );
    }

    @Override
    public Optional<ProductVelocityDetailResponse> getProductVelocityDetail(
            UUID productUuid,
            LocalDate fromDate,
            LocalDate toDate,
            OffsetDateTime fromTimestamp,
            OffsetDateTime toTimestamp,
            LocalDate prevFromDate,
            LocalDate prevToDate,
            OffsetDateTime prevFromTimestamp,
            OffsetDateTime prevToTimestamp,
            long periodDays,
            String businessTimeZone
    ) {
        var thresholds = getVelocityThresholdSettings();
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("productUuid", productUuid)
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("fromTimestamp", fromTimestamp)
                .addValue("toTimestamp", toTimestamp)
                .addValue("prevFromDate", prevFromDate)
                .addValue("prevToDate", prevToDate)
                .addValue("prevFromTimestamp", prevFromTimestamp)
                .addValue("prevToTimestamp", prevToTimestamp)
                .addValue("periodDays", BigDecimal.valueOf(periodDays))
                .addValue("fastDailyDemandThreshold", thresholds.fastDailyDemandThreshold())
                .addValue("fastMinimumUnits", thresholds.fastMinimumUnits())
                .addValue("fastSellingDays", thresholds.fastSellingDays())
                .addValue("mediumDailyDemandThreshold", thresholds.mediumDailyDemandThreshold())
                .addValue("mediumMinimumUnits", thresholds.mediumMinimumUnits())
                .addValue("mediumSellingDays", thresholds.mediumSellingDays())
                .addValue("businessTimeZone", businessTimeZone);

        String itemSql = velocityBaseCte(true) + " SELECT * FROM classified";
        List<ProductVelocityItem> found = jdbcTemplate.query(itemSql, params, velocityItemMapper);
        if (found.isEmpty()) {
            return Optional.empty();
        }

        LocalDate trendStart = toDate.withDayOfMonth(1).minusMonths(5);
        params.addValue("trendStart", trendStart);
        params.addValue("trendStartTs", trendStart.atStartOfDay(java.time.ZoneId.of(businessTimeZone)).toOffsetDateTime());

        String trendSql = """
            WITH months AS (
                SELECT generate_series(
                    CAST(:trendStart AS date),
                    date_trunc('month', CAST(:toDate AS timestamp))::date,
                    interval '1 month'
                )::date AS month_start
            ),
            target_product AS (
                SELECT id FROM products WHERE uuid = :productUuid
            ),
            sold AS (
                SELECT date_trunc('month', s.sale_date::timestamp)::date AS month_start,
                       COALESCE(SUM(sp.quantity), 0) AS qty,
                       COALESCE(SUM(sp.taxable_amount), 0) AS rev
                FROM sales_products sp
                JOIN sales s ON s.id = sp.sale_id
                JOIN target_product tp ON tp.id = sp.product_id
                WHERE s.status = 'COMPLETED'
                  AND s.sale_date BETWEEN :trendStart AND :toDate
                GROUP BY 1
            ),
            returned AS (
                SELECT date_trunc('month', (sr.return_date AT TIME ZONE :businessTimeZone))::date AS month_start,
                       COALESCE(SUM(srp.quantity), 0) AS qty,
                       COALESCE(SUM(srp.taxable_amount), 0) AS rev
                FROM sales_return_products srp
                JOIN sales_returns sr ON sr.id = srp.sales_return_id
                JOIN sales s ON s.id = sr.sale_id
                JOIN target_product tp ON tp.id = srp.product_id
                WHERE sr.status IN ('ACCEPTED', 'PARTIALLY_REFUNDED', 'REFUNDED')
                  AND s.status = 'COMPLETED'
                  AND sr.return_date >= :trendStartTs
                  AND sr.return_date < :toTimestamp
                GROUP BY 1
            )
            SELECT m.month_start,
                   GREATEST(0, COALESCE(so.qty, 0) - COALESCE(re.qty, 0)) AS net_units_sold,
                   COALESCE(so.rev, 0) - COALESCE(re.rev, 0) AS net_revenue
            FROM months m
            LEFT JOIN sold so ON so.month_start = m.month_start
            LEFT JOIN returned re ON re.month_start = m.month_start
            ORDER BY m.month_start ASC
            """;

        List<MonthlySalesPoint> trend = jdbcTemplate.query(trendSql, params, (rs, rowNum) -> new MonthlySalesPoint(
                rs.getObject("month_start", LocalDate.class),
                rs.getBigDecimal("net_units_sold"),
                rs.getBigDecimal("net_revenue")
        ));

        return Optional.of(new ProductVelocityDetailResponse(fromDate, toDate, found.get(0), trend));
    }

    @Override
    public Optional<ProductProcurementResponse> getProductProcurementIntelligence(
            UUID productUuid,
            LocalDate fromDate,
            LocalDate toDate,
            UUID supplierUuid,
            String search,
            String sortBy,
            int page,
            int size,
            boolean exportAll
    ) {
        List<Map<String, Object>> productRows = jdbcTemplate.queryForList(
                "SELECT id, selling_price FROM products WHERE uuid = :productUuid",
                new MapSqlParameterSource("productUuid", productUuid)
        );
        if (productRows.isEmpty()) {
            return Optional.empty();
        }
        Long productId = ((Number) productRows.get(0).get("id")).longValue();
        BigDecimal sellingPrice = (BigDecimal) productRows.get(0).get("selling_price");
        if (sellingPrice == null) sellingPrice = BigDecimal.ZERO;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("productId", productId)
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("supplierUuid", supplierUuid)
                .addValue("search", search)
                .addValue("limit", size)
                .addValue("offset", page * size);

        String baseLinesCte = """
            WITH ret_by_line AS (
                SELECT prp.purchase_product_id,
                       COALESCE(SUM(prp.quantity), 0) AS returned_qty
                FROM purchase_return_products prp
                WHERE prp.product_id = :productId
                GROUP BY prp.purchase_product_id
            ),
            purchase_lines AS (
                SELECT
                    pu.id AS purchase_id,
                    pu.uuid AS purchase_uuid,
                    pu.purchase_number,
                    pu.supplier_invoice_no,
                    pu.purchase_date,
                    pu.received_at,
                    pu.status AS purchase_status,
                    s.id AS supplier_id,
                    s.uuid AS supplier_uuid,
                    s.supplier_name,
                    COALESCE(s.supplier_code, '') AS supplier_code,
                    pp.quantity AS quantity_ordered,
                    CASE WHEN pu.status = 'RECEIVED' THEN pp.quantity ELSE 0::numeric END AS quantity_received,
                    COALESCE(r.returned_qty, 0) AS returned_quantity,
                    GREATEST(0::numeric, (CASE WHEN pu.status = 'RECEIVED' THEN pp.quantity ELSE 0::numeric END) - COALESCE(r.returned_qty, 0)) AS net_received_quantity,
                    pp.purchase_price AS base_unit_rate,
                    pp.discount_amount,
                    ROUND((pp.quantity * pp.purchase_price - pp.discount_amount) / NULLIF(pp.quantity, 0), 2) AS discount_adjusted_unit_rate,
                    pp.tax_percent,
                    pp.tax_amount,
                    ROUND(pp.tax_amount / NULLIF(pp.quantity, 0), 2) AS tax_amount_per_unit,
                    ROUND(pp.line_total / NULLIF(pp.quantity, 0), 2) AS tax_inclusive_unit_rate,
                    pp.line_total
                FROM purchase_products pp
                JOIN purchases pu ON pu.id = pp.purchase_id
                JOIN suppliers s ON s.id = pu.supplier_id
                LEFT JOIN ret_by_line r ON r.purchase_product_id = pp.id
                WHERE pp.product_id = :productId
                  AND pu.purchase_date BETWEEN CAST(:fromDate AS date) AND CAST(:toDate AS date)
            )
            """;

        // 1. Supplier price comparison (strictly RECEIVED purchases)
        String comparisonSql = baseLinesCte + """
            , received_lines AS (
                SELECT * FROM purchase_lines WHERE purchase_status = 'RECEIVED'
            ),
            supplier_agg AS (
                SELECT
                    rl.supplier_uuid,
                    rl.supplier_name,
                    MAX(rl.supplier_code) AS supplier_code,
                    MAX(rl.purchase_date) AS latest_purchase_date,
                    CAST(MAX(rl.received_at) AS date) AS latest_received_date,
                    (ARRAY_AGG(rl.purchase_number ORDER BY rl.purchase_date DESC, rl.purchase_id DESC))[1] AS last_purchase_reference,
                    (ARRAY_AGG(rl.supplier_invoice_no ORDER BY rl.purchase_date DESC, rl.purchase_id DESC))[1] AS last_supplier_invoice_no,
                    (ARRAY_AGG(rl.discount_adjusted_unit_rate ORDER BY rl.purchase_date DESC, rl.purchase_id DESC))[1] AS latest_rate_excl_tax,
                    (ARRAY_AGG(rl.tax_inclusive_unit_rate ORDER BY rl.purchase_date DESC, rl.purchase_id DESC))[1] AS latest_rate_incl_tax,
                    (ARRAY_AGG(rl.discount_adjusted_unit_rate ORDER BY rl.purchase_date DESC, rl.purchase_id DESC))[2] AS previous_rate_excl_tax,
                    (ARRAY_AGG(rl.tax_inclusive_unit_rate ORDER BY rl.purchase_date DESC, rl.purchase_id DESC))[2] AS previous_rate_incl_tax,
                    (ARRAY_AGG(rl.net_received_quantity ORDER BY rl.purchase_date DESC, rl.purchase_id DESC))[1] AS latest_received_quantity,
                    MIN(rl.discount_adjusted_unit_rate) AS lowest_rate_excl_tax,
                    MAX(rl.discount_adjusted_unit_rate) AS highest_rate_excl_tax,
                    ROUND(
                        SUM(rl.discount_adjusted_unit_rate * rl.quantity_received)
                        / NULLIF(SUM(rl.quantity_received), 0),
                        2
                    ) AS weighted_avg_excl_tax,
                    MIN(rl.tax_inclusive_unit_rate) AS lowest_rate_incl_tax,
                    MAX(rl.tax_inclusive_unit_rate) AS highest_rate_incl_tax,
                    ROUND(
                        SUM(rl.tax_inclusive_unit_rate * rl.quantity_received)
                        / NULLIF(SUM(rl.quantity_received), 0),
                        2
                    ) AS weighted_avg_incl_tax,
                    COALESCE(SUM(rl.quantity_ordered), 0) AS total_purchased_qty,
                    COALESCE(SUM(rl.quantity_received), 0) AS total_received_qty,
                    COALESCE(SUM(rl.returned_quantity), 0) AS total_returned_qty,
                    COALESCE(SUM(rl.net_received_quantity), 0) AS total_net_qty,
                    COUNT(DISTINCT rl.purchase_id) AS transaction_count,
                    ROUND(COALESCE(SUM(rl.discount_adjusted_unit_rate * rl.quantity_received), 0), 2) AS total_value_excl_tax,
                    ROUND(COALESCE(SUM(rl.tax_inclusive_unit_rate * rl.quantity_received), 0), 2) AS total_value_incl_tax
                FROM received_lines rl
                GROUP BY rl.supplier_uuid, rl.supplier_name
            ),
            ranked_agg AS (
                SELECT
                    sa.*,
                    MIN(sa.lowest_rate_excl_tax) OVER () AS global_lowest_excl,
                    MAX(sa.highest_rate_excl_tax) OVER () AS global_highest_excl,
                    MAX(sa.latest_purchase_date) OVER () AS global_latest_date
                FROM supplier_agg sa
            )
            SELECT
                supplier_uuid,
                supplier_name,
                supplier_code,
                latest_purchase_date,
                latest_received_date,
                last_purchase_reference,
                last_supplier_invoice_no,
                latest_rate_excl_tax,
                latest_rate_incl_tax,
                previous_rate_excl_tax,
                previous_rate_incl_tax,
                latest_received_quantity,
                lowest_rate_excl_tax,
                highest_rate_excl_tax,
                COALESCE(weighted_avg_excl_tax, latest_rate_excl_tax) AS weighted_avg_excl_tax,
                lowest_rate_incl_tax,
                highest_rate_incl_tax,
                COALESCE(weighted_avg_incl_tax, latest_rate_incl_tax) AS weighted_avg_incl_tax,
                total_purchased_qty,
                total_received_qty,
                total_returned_qty,
                total_net_qty,
                transaction_count,
                total_value_excl_tax,
                total_value_incl_tax,
                (lowest_rate_excl_tax = global_lowest_excl) AS is_lowest,
                (latest_purchase_date = global_latest_date) AS is_most_recent,
                (highest_rate_excl_tax = global_highest_excl) AS is_highest,
                (
                    weighted_avg_excl_tax IS NOT NULL
                    AND weighted_avg_excl_tax > 0
                    AND latest_rate_excl_tax > weighted_avg_excl_tax * 1.10
                ) AS is_significant_increase
            FROM ranked_agg
            ORDER BY latest_purchase_date DESC, weighted_avg_excl_tax ASC NULLS LAST
            """;

        List<SupplierPriceComparison> comparisons = jdbcTemplate.query(comparisonSql, params, (rs, rowNum) -> new SupplierPriceComparison(
                rs.getObject("supplier_uuid", UUID.class),
                rs.getString("supplier_name"),
                rs.getString("supplier_code"),
                rs.getObject("latest_purchase_date", LocalDate.class),
                rs.getObject("latest_received_date", LocalDate.class),
                rs.getString("last_purchase_reference"),
                rs.getString("last_supplier_invoice_no"),
                rs.getBigDecimal("latest_rate_excl_tax"),
                rs.getBigDecimal("latest_rate_incl_tax"),
                rs.getBigDecimal("previous_rate_excl_tax"),
                rs.getBigDecimal("previous_rate_incl_tax"),
                rs.getBigDecimal("latest_received_quantity"),
                rs.getBigDecimal("lowest_rate_excl_tax"),
                rs.getBigDecimal("highest_rate_excl_tax"),
                rs.getBigDecimal("weighted_avg_excl_tax"),
                rs.getBigDecimal("lowest_rate_incl_tax"),
                rs.getBigDecimal("highest_rate_incl_tax"),
                rs.getBigDecimal("weighted_avg_incl_tax"),
                rs.getBigDecimal("total_purchased_qty"),
                rs.getBigDecimal("total_received_qty"),
                rs.getBigDecimal("total_returned_qty"),
                rs.getBigDecimal("total_net_qty"),
                rs.getLong("transaction_count"),
                rs.getBigDecimal("total_value_excl_tax"),
                rs.getBigDecimal("total_value_incl_tax"),
                rs.getBoolean("is_lowest"),
                rs.getBoolean("is_most_recent"),
                rs.getBoolean("is_highest"),
                rs.getBoolean("is_significant_increase")
        ));

        // 2. Chronological price trend (strictly RECEIVED purchases)
        String trendSql = baseLinesCte + """
            , received_lines AS (
                SELECT * FROM purchase_lines WHERE purchase_status = 'RECEIVED'
            ),
            overall AS (
                SELECT ROUND(
                    SUM(discount_adjusted_unit_rate * quantity_received)
                    / NULLIF(SUM(quantity_received), 0),
                    2
                ) AS overall_weighted_avg
                FROM received_lines
            )
            SELECT
                rl.purchase_date,
                rl.supplier_uuid,
                rl.supplier_name,
                rl.purchase_number,
                rl.quantity_received AS quantity,
                rl.net_received_quantity AS net_quantity,
                rl.discount_adjusted_unit_rate AS unit_rate_excl_tax,
                rl.tax_inclusive_unit_rate AS unit_rate_incl_tax,
                COALESCE(o.overall_weighted_avg, rl.discount_adjusted_unit_rate) AS overall_weighted_avg_excl_tax
            FROM received_lines rl
            CROSS JOIN overall o
            ORDER BY rl.purchase_date ASC, rl.purchase_id ASC
            """;

        List<PurchasePriceTrendPoint> trend = jdbcTemplate.query(trendSql, params, (rs, rowNum) -> new PurchasePriceTrendPoint(
                rs.getObject("purchase_date", LocalDate.class),
                rs.getObject("supplier_uuid", UUID.class),
                rs.getString("supplier_name"),
                rs.getString("purchase_number"),
                rs.getBigDecimal("quantity"),
                rs.getBigDecimal("net_quantity"),
                rs.getBigDecimal("unit_rate_excl_tax"),
                rs.getBigDecimal("unit_rate_incl_tax"),
                rs.getBigDecimal("overall_weighted_avg_excl_tax")
        ));

        // 3. Paginated purchase history (all matching statuses; DRAFT/CANCELLED shown with status badge)
        String historyWhere = """
            WHERE (CAST(:supplierUuid AS UUID) IS NULL OR supplier_uuid = :supplierUuid)
              AND (
                  CAST(:search AS VARCHAR) IS NULL
                  OR LOWER(supplier_name) LIKE LOWER(CONCAT('%', CAST(:search AS VARCHAR), '%'))
                  OR LOWER(supplier_invoice_no) LIKE LOWER(CONCAT('%', CAST(:search AS VARCHAR), '%'))
                  OR LOWER(purchase_number) LIKE LOWER(CONCAT('%', CAST(:search AS VARCHAR), '%'))
              )
            """;

        String historyOrder = switch (sortBy == null ? "purchaseDateDesc" : sortBy) {
            case "purchaseDateAsc" -> "ORDER BY purchase_date ASC, purchase_id ASC";
            case "supplierAsc" -> "ORDER BY supplier_name ASC, purchase_date DESC, purchase_id DESC";
            case "rateAsc" -> "ORDER BY discount_adjusted_unit_rate ASC, purchase_date DESC";
            case "rateDesc" -> "ORDER BY discount_adjusted_unit_rate DESC, purchase_date DESC";
            case "qtyDesc" -> "ORDER BY net_received_quantity DESC, purchase_date DESC";
            default -> "ORDER BY purchase_date DESC, purchase_id DESC";
        };

        String countHistorySql = baseLinesCte + " SELECT COUNT(*) FROM purchase_lines " + historyWhere;
        Long totalObj = jdbcTemplate.queryForObject(countHistorySql, params, Long.class);
        long totalElements = totalObj != null ? totalObj : 0L;

        String historySql = baseLinesCte + " SELECT * FROM purchase_lines " + historyWhere + " " + historyOrder
                + (exportAll ? "" : " LIMIT :limit OFFSET :offset");

        List<SupplierPurchaseHistoryItem> history = jdbcTemplate.query(historySql, params, (rs, rowNum) -> new SupplierPurchaseHistoryItem(
                rs.getObject("purchase_uuid", UUID.class),
                rs.getString("purchase_number"),
                rs.getString("supplier_invoice_no"),
                rs.getObject("purchase_date", LocalDate.class),
                rs.getObject("received_at", OffsetDateTime.class),
                rs.getString("purchase_status"),
                rs.getObject("supplier_uuid", UUID.class),
                rs.getString("supplier_name"),
                rs.getBigDecimal("quantity_ordered"),
                rs.getBigDecimal("quantity_received"),
                rs.getBigDecimal("returned_quantity"),
                rs.getBigDecimal("net_received_quantity"),
                rs.getBigDecimal("base_unit_rate"),
                rs.getBigDecimal("discount_amount"),
                rs.getBigDecimal("discount_adjusted_unit_rate"),
                rs.getBigDecimal("tax_percent"),
                rs.getBigDecimal("tax_amount"),
                rs.getBigDecimal("tax_amount_per_unit"),
                rs.getBigDecimal("tax_inclusive_unit_rate"),
                rs.getBigDecimal("line_total")
        ));

        int totalPages = exportAll ? 1 : (totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size));

        // 4. Lifetime distinct supplier count & procurement insights summary
        Long lifetimeSupObj = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(DISTINCT pu.supplier_id)::bigint
                FROM purchase_products pp
                JOIN purchases pu ON pu.id = pp.purchase_id
                WHERE pp.product_id = :productId
                  AND pu.status = 'RECEIVED'
                """,
                params,
                Long.class
        );
        long lifetimeSupplierCount = lifetimeSupObj != null ? lifetimeSupObj : 0L;
        ProcurementInsights insights = buildProcurementInsights(comparisons, trend, sellingPrice, lifetimeSupplierCount);

        return Optional.of(new ProductProcurementResponse(
                productUuid, fromDate, toDate, insights, comparisons, trend, history, page, size, totalElements, totalPages
        ));
    }

    private ProcurementInsights buildProcurementInsights(
            List<SupplierPriceComparison> comparisons,
            List<PurchasePriceTrendPoint> trend,
            BigDecimal sellingPrice,
            long lifetimeSupplierCount
    ) {
        String limitation = "Historical supplier rates reflect received purchase lines (discount-adjusted, tax-exclusive unless noted) and are not live supplier quotations. Supplier lead times and freight/landed costs are not configured in the current ERP schema.";
        if (trend.isEmpty() || comparisons.isEmpty()) {
            return new ProcurementInsights(
                    null, null, null, null, null, null, null, null, null,
                    lifetimeSupplierCount, 0L, "INSUFFICIENT_DATA", null, limitation,
                    (long) comparisons.size(), BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, 0L, null, null, null,
                    null, null
            );
        }

        PurchasePriceTrendPoint latest = trend.get(trend.size() - 1);
        BigDecimal overallWeightedAvg = latest.overallWeightedAvgExclTax();

        SupplierPriceComparison lowestComp = comparisons.stream()
                .filter(c -> c.lowestHistoricalRateExclTax() != null)
                .min(java.util.Comparator.comparing(SupplierPriceComparison::lowestHistoricalRateExclTax))
                .orElse(comparisons.get(0));

        BigDecimal highestRate = comparisons.stream()
                .map(SupplierPriceComparison::highestHistoricalRateExclTax)
                .filter(java.util.Objects::nonNull)
                .max(BigDecimal::compareTo)
                .orElse(null);

        String trendDir = "INSUFFICIENT_DATA";
        if (trend.size() >= 2) {
            PurchasePriceTrendPoint prev = trend.get(trend.size() - 2);
            if (prev.unitRateExclTax() != null && prev.unitRateExclTax().compareTo(BigDecimal.ZERO) > 0 && latest.unitRateExclTax() != null) {
                BigDecimal pct = latest.unitRateExclTax().subtract(prev.unitRateExclTax())
                        .divide(prev.unitRateExclTax(), 4, java.math.RoundingMode.HALF_UP)
                        .multiply(BigDecimal.valueOf(100));
                if (pct.compareTo(BigDecimal.valueOf(3)) >= 0) trendDir = "INCREASING";
                else if (pct.compareTo(BigDecimal.valueOf(-3)) <= 0) trendDir = "DECREASING";
                else trendDir = "STABLE";
            }
        }

        BigDecimal marginPct = null;
        if (sellingPrice != null && sellingPrice.compareTo(BigDecimal.ZERO) > 0
                && overallWeightedAvg != null && overallWeightedAvg.compareTo(BigDecimal.ZERO) > 0) {
            marginPct = sellingPrice.subtract(overallWeightedAvg)
                    .divide(sellingPrice, 4, java.math.RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100))
                    .setScale(1, java.math.RoundingMode.HALF_UP);
        }

        long periodSupplierCount = comparisons.size();
        BigDecimal totalPurchasedQty = comparisons.stream()
                .map(SupplierPriceComparison::totalPurchasedQuantity)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalReceivedQty = comparisons.stream()
                .map(SupplierPriceComparison::totalReceivedQuantity)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalReturnedQty = comparisons.stream()
                .map(SupplierPriceComparison::totalReturnedQuantity)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal netRetainedQty = totalReceivedQty.subtract(totalReturnedQty);
        long purchaseTransactionCount = comparisons.stream()
                .mapToLong(SupplierPriceComparison::transactionCount)
                .sum();
        BigDecimal averageReceivedQty = purchaseTransactionCount > 0
                ? totalReceivedQty.divide(BigDecimal.valueOf(purchaseTransactionCount), 2, java.math.RoundingMode.HALF_UP)
                : null;
        BigDecimal returnPercentage = totalReceivedQty.compareTo(BigDecimal.ZERO) > 0
                ? totalReturnedQty.multiply(BigDecimal.valueOf(100))
                        .divide(totalReceivedQty, 2, java.math.RoundingMode.HALF_UP)
                : null;

        BigDecimal previousRateExcl = null;
        BigDecimal previousRateIncl = null;
        BigDecimal priceChangePercent = null;
        if (trend.size() >= 2) {
            PurchasePriceTrendPoint previous = trend.get(trend.size() - 2);
            previousRateExcl = previous.unitRateExclTax();
            previousRateIncl = previous.unitRateInclTax();
            if (previousRateExcl != null
                    && previousRateExcl.compareTo(BigDecimal.ZERO) > 0
                    && latest.unitRateExclTax() != null) {
                priceChangePercent = latest.unitRateExclTax().subtract(previousRateExcl)
                        .divide(previousRateExcl, 4, java.math.RoundingMode.HALF_UP)
                        .multiply(BigDecimal.valueOf(100))
                        .setScale(2, java.math.RoundingMode.HALF_UP);
            }
        }

        return new ProcurementInsights(
                latest.supplierName(),
                latest.purchaseDate(),
                latest.unitRateExclTax(),
                latest.unitRateInclTax(),
                latest.netQuantity(),
                overallWeightedAvg,
                lowestComp.lowestHistoricalRateExclTax(),
                highestRate,
                lowestComp.supplierName(),
                lifetimeSupplierCount,
                trend.size(),
                trendDir,
                marginPct,
                limitation,
                periodSupplierCount,
                totalPurchasedQty,
                totalReceivedQty,
                totalReturnedQty,
                netRetainedQty,
                purchaseTransactionCount,
                previousRateExcl,
                previousRateIncl,
                priceChangePercent,
                averageReceivedQty,
                returnPercentage
        );
    }

    @Override
    public StockVelocityResponse.SupplierProductMatrixResponse getSupplierProductMatrix(
            LocalDate fromDate,
            LocalDate toDate,
            UUID supplierUuid,
            UUID productUuid,
            UUID brandUuid,
            UUID categoryUuid,
            String search,
            String sortBy,
            int page,
            int size
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("fromDate", fromDate, java.sql.Types.DATE)
                .addValue("toDate", toDate, java.sql.Types.DATE)
                .addValue("limit", size)
                .addValue("offset", page * size);

        StringBuilder filterWhere = new StringBuilder("WHERE 1=1");
        if (supplierUuid != null) {
            filterWhere.append(" AND supplier_uuid = :supplierUuid");
            params.addValue("supplierUuid", supplierUuid);
        }
        if (productUuid != null) {
            filterWhere.append(" AND product_uuid = :productUuid");
            params.addValue("productUuid", productUuid);
        }
        if (brandUuid != null) {
            filterWhere.append(" AND brand_uuid = :brandUuid");
            params.addValue("brandUuid", brandUuid);
        }
        if (categoryUuid != null) {
            filterWhere.append(" AND category_uuid = :categoryUuid");
            params.addValue("categoryUuid", categoryUuid);
        }
        if (search != null && !search.isBlank()) {
            String trimmed = search.trim();
            filterWhere.append("""
                     AND (LOWER(product_name) LIKE :search
                          OR LOWER(product_code) LIKE :search
                          OR LOWER(COALESCE(part_no, '')) LIKE :search
                          OR barcode = :exactSearch
                          OR LOWER(COALESCE(brand_name, '')) LIKE :search
                          OR LOWER(supplier_name) LIKE :search
                          OR LOWER(supplier_code) LIKE :search)
                    """);
            params.addValue("search", "%" + trimmed.toLowerCase(java.util.Locale.ROOT) + "%");
            params.addValue("exactSearch", trimmed);
        }

        String orderBy = switch (sortBy != null ? sortBy : "productAsc") {
            case "supplierAsc" -> "supplier_name ASC, product_name ASC, weighted_avg_excl_tax ASC NULLS LAST";
            case "lastPurchaseDesc" -> "last_purchase_date DESC, product_name ASC";
            case "rateAsc" -> "weighted_avg_excl_tax ASC NULLS LAST, product_name ASC";
            case "rateDesc" -> "weighted_avg_excl_tax DESC NULLS LAST, product_name ASC";
            case "qtyDesc" -> "total_net_qty DESC, product_name ASC";
            default -> "product_name ASC, weighted_avg_excl_tax ASC NULLS LAST, supplier_name ASC";
        };

        String matrixCte = """
            WITH ret_by_line AS (
                SELECT prp.purchase_product_id,
                       COALESCE(SUM(prp.quantity), 0) AS returned_qty
                FROM purchase_return_products prp
                GROUP BY prp.purchase_product_id
            ),
            received_lines AS (
                SELECT
                    p.uuid AS product_uuid,
                    p.product_code,
                    p.part_no,
                    p.barcode,
                    p.name AS product_name,
                    pb.uuid AS brand_uuid,
                    pb.name AS brand_name,
                    pc.uuid AS category_uuid,
                    pc.name AS category_name,
                    p.unit,
                    COALESCE(p.qty, 0) AS available_stock,
                    s.uuid AS supplier_uuid,
                    s.supplier_name,
                    COALESCE(s.supplier_code, '') AS supplier_code,
                    COALESCE(s.phone, '') AS supplier_phone,
                    pu.id AS purchase_id,
                    pu.purchase_number,
                    pu.purchase_date,
                    pp.quantity AS purchased_quantity,
                    COALESCE(r.returned_qty, 0) AS returned_quantity,
                    GREATEST(0::numeric, pp.quantity - COALESCE(r.returned_qty, 0)) AS net_received_quantity,
                    ROUND((pp.quantity * pp.purchase_price - pp.discount_amount) / NULLIF(pp.quantity, 0), 2) AS rate_excl_tax,
                    ROUND(pp.line_total / NULLIF(pp.quantity, 0), 2) AS rate_incl_tax
                FROM purchase_products pp
                JOIN purchases pu ON pu.id = pp.purchase_id
                JOIN products p ON p.id = pp.product_id
                LEFT JOIN product_brands pb ON pb.id = p.brand_id
                LEFT JOIN product_categories pc ON pc.id = p.category_id
                JOIN suppliers s ON s.id = pu.supplier_id
                LEFT JOIN ret_by_line r ON r.purchase_product_id = pp.id
                WHERE pu.status = 'RECEIVED'
                  AND pu.purchase_date BETWEEN :fromDate AND :toDate
            ),
            pair_agg AS (
                SELECT
                    product_uuid,
                    MAX(product_code) AS product_code,
                    MAX(part_no) AS part_no,
                    MAX(barcode) AS barcode,
                    MAX(product_name) AS product_name,
                    MAX(brand_uuid::text)::uuid AS brand_uuid,
                    MAX(brand_name) AS brand_name,
                    MAX(category_uuid::text)::uuid AS category_uuid,
                    MAX(category_name) AS category_name,
                    MAX(unit) AS unit,
                    MAX(available_stock) AS available_stock,
                    supplier_uuid,
                    MAX(supplier_name) AS supplier_name,
                    MAX(supplier_code) AS supplier_code,
                    MAX(supplier_phone) AS supplier_phone,
                    COUNT(*) AS transaction_count,
                    COALESCE(SUM(purchased_quantity), 0) AS total_purchased_qty,
                    COALESCE(SUM(returned_quantity), 0) AS total_returned_qty,
                    COALESCE(SUM(net_received_quantity), 0) AS total_net_qty,
                    ROUND(COALESCE(SUM(rate_excl_tax * net_received_quantity), 0), 2) AS total_value_excl_tax,
                    MAX(purchase_date) AS last_purchase_date,
                    (ARRAY_AGG(purchase_number ORDER BY purchase_date DESC, purchase_id DESC))[1] AS last_purchase_reference,
                    (ARRAY_AGG(rate_excl_tax ORDER BY purchase_date DESC, purchase_id DESC))[1] AS last_rate_excl_tax,
                    (ARRAY_AGG(rate_incl_tax ORDER BY purchase_date DESC, purchase_id DESC))[1] AS last_rate_incl_tax,
                    (ARRAY_AGG(rate_excl_tax ORDER BY purchase_date DESC, purchase_id DESC))[2] AS prev_rate_excl_tax,
                    (ARRAY_AGG(rate_incl_tax ORDER BY purchase_date DESC, purchase_id DESC))[2] AS prev_rate_incl_tax,
                    COALESCE(
                        ROUND(SUM(rate_excl_tax * net_received_quantity) / NULLIF(SUM(net_received_quantity), 0), 2),
                        (ARRAY_AGG(rate_excl_tax ORDER BY purchase_date DESC, purchase_id DESC))[1]
                    ) AS weighted_avg_excl_tax,
                    COALESCE(
                        ROUND(SUM(rate_incl_tax * net_received_quantity) / NULLIF(SUM(net_received_quantity), 0), 2),
                        (ARRAY_AGG(rate_incl_tax ORDER BY purchase_date DESC, purchase_id DESC))[1]
                    ) AS weighted_avg_incl_tax,
                    MIN(rate_excl_tax) AS min_rate_excl_tax,
                    MAX(rate_excl_tax) AS max_rate_excl_tax
                FROM received_lines
                GROUP BY product_uuid, supplier_uuid
            ),
            ranked_pairs AS (
                SELECT *,
                    MIN(weighted_avg_excl_tax) OVER (PARTITION BY product_uuid) AS product_min_weighted_avg,
                    MAX(last_purchase_date) OVER (PARTITION BY product_uuid) AS product_max_last_date,
                    COUNT(*) OVER (PARTITION BY product_uuid) AS product_supplier_count
                FROM pair_agg
            ),
            filtered_pairs AS (
                SELECT *
                FROM ranked_pairs
                """ + filterWhere + "\n)\n";

        Long totalObj = jdbcTemplate.queryForObject(
                matrixCte + "SELECT COUNT(*) FROM filtered_pairs",
                params,
                Long.class
        );
        long totalElements = totalObj != null ? totalObj : 0L;
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);

        List<StockVelocityResponse.SupplierProductMatrixItem> items = jdbcTemplate.query(
                matrixCte + """
                SELECT
                    product_uuid, product_code, part_no, product_name, brand_name, category_name, unit, available_stock,
                    supplier_uuid, supplier_name, supplier_code, supplier_phone,
                    transaction_count, total_purchased_qty, total_returned_qty, total_net_qty, total_value_excl_tax,
                    last_purchase_date, last_purchase_reference,
                    last_rate_excl_tax, last_rate_incl_tax, prev_rate_excl_tax, prev_rate_incl_tax,
                    weighted_avg_excl_tax, weighted_avg_incl_tax,
                    min_rate_excl_tax, max_rate_excl_tax,
                    (weighted_avg_excl_tax IS NOT NULL AND weighted_avg_excl_tax = product_min_weighted_avg) AS lowest_for_product,
                    (last_purchase_date IS NOT NULL AND last_purchase_date = product_max_last_date) AS most_recent_for_product,
                    product_supplier_count
                FROM filtered_pairs
                ORDER BY\s""" + orderBy + "\nLIMIT :limit OFFSET :offset",
                params,
                (rs, rowNum) -> new StockVelocityResponse.SupplierProductMatrixItem(
                        rs.getObject("product_uuid", UUID.class),
                        rs.getString("product_code"),
                        rs.getString("part_no"),
                        rs.getString("product_name"),
                        rs.getString("brand_name"),
                        rs.getString("category_name"),
                        rs.getString("unit"),
                        rs.getBigDecimal("available_stock"),
                        rs.getObject("supplier_uuid", UUID.class),
                        rs.getString("supplier_name"),
                        rs.getString("supplier_code"),
                        rs.getString("supplier_phone"),
                        rs.getLong("transaction_count"),
                        rs.getBigDecimal("total_purchased_qty"),
                        rs.getBigDecimal("total_returned_qty"),
                        rs.getBigDecimal("total_net_qty"),
                        rs.getBigDecimal("total_value_excl_tax"),
                        rs.getObject("last_purchase_date", LocalDate.class),
                        rs.getString("last_purchase_reference"),
                        rs.getBigDecimal("last_rate_excl_tax"),
                        rs.getBigDecimal("last_rate_incl_tax"),
                        rs.getBigDecimal("prev_rate_excl_tax"),
                        rs.getBigDecimal("prev_rate_incl_tax"),
                        rs.getBigDecimal("weighted_avg_excl_tax"),
                        rs.getBigDecimal("weighted_avg_incl_tax"),
                        rs.getBigDecimal("min_rate_excl_tax"),
                        rs.getBigDecimal("max_rate_excl_tax"),
                        rs.getBoolean("lowest_for_product"),
                        rs.getBoolean("most_recent_for_product"),
                        rs.getLong("product_supplier_count")
                )
        );

        return new StockVelocityResponse.SupplierProductMatrixResponse(
                fromDate, toDate, items, page, size, totalElements, totalPages
        );
    }
}
