package com.autoparts.erp.inventory.repository;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.inventory.dto.RequirementListDtos.*;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

import java.math.BigDecimal;
@Repository
public class RequirementListRepository {

    private static final Set<String> VALID_STATUSES = Set.of(
            "DRAFT", "READY_TO_PURCHASE", "SHARED", "PURCHASED", "CANCELLED"
    );

    private final NamedParameterJdbcTemplate jdbc;

    public RequirementListRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public PageResponse<ListResponse> listPaged(String status, String search, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("limit", safeSize)
                .addValue("offset", safePage * safeSize);

        StringBuilder where = new StringBuilder("WHERE 1=1");
        if (status != null && !status.isBlank()) {
            where.append(" AND l.status = :status");
            params.addValue("status", status.trim());
        }
        if (search != null && !search.isBlank()) {
            String trimmed = search.trim();
            where.append("""
                     AND (
                        LOWER(l.title) LIKE :pattern
                        OR LOWER(l.reference_number) LIKE :pattern
                        OR EXISTS (
                            SELECT 1
                            FROM inventory_requirement_items i
                            LEFT JOIN products pr ON pr.id = i.product_id
                            WHERE i.list_id = l.id
                              AND (
                                  LOWER(i.display_name) LIKE :pattern
                                  OR LOWER(COALESCE(i.part_no, '')) LIKE :pattern
                                  OR LOWER(COALESCE(i.product_code, '')) LIKE :pattern
                                  OR LOWER(COALESCE(i.brand_name, '')) LIKE :pattern
                                  OR pr.barcode = :exactSearch
                              )
                        )
                     )
                    """);
            params.addValue("pattern", "%" + trimmed.toLowerCase() + "%");
            params.addValue("exactSearch", trimmed);
        }

        Long total = jdbc.queryForObject(
                "SELECT COUNT(*) FROM inventory_requirement_lists l " + where,
                params,
                Long.class
        );
        List<ListResponse> rows = jdbc.query(
                "SELECT l.* FROM inventory_requirement_lists l " + where +
                        " ORDER BY l.updated_at DESC, l.id DESC LIMIT :limit OFFSET :offset",
                params,
                (rs, rowNum) -> mapList(
                        rs.getLong("id"),
                        rs.getObject("uuid", UUID.class),
                        rs.getString("reference_number"),
                        rs.getString("title"),
                        rs.getString("status"),
                        rs.getString("notes"),
                        rs.getString("created_by"),
                        toInstant(rs.getTimestamp("created_at")),
                        toInstant(rs.getTimestamp("updated_at"))
                )
        );
        return PageResponse.of(rows, safePage, safeSize, total != null ? total : 0L);
    }

    public Optional<ListResponse> findByUuid(UUID uuid) {
        List<ListResponse> rows = jdbc.query(
                "SELECT * FROM inventory_requirement_lists WHERE uuid = :uuid",
                new MapSqlParameterSource("uuid", uuid),
                (rs, rowNum) -> mapList(
                        rs.getLong("id"),
                        rs.getObject("uuid", UUID.class),
                        rs.getString("reference_number"),
                        rs.getString("title"),
                        rs.getString("status"),
                        rs.getString("notes"),
                        rs.getString("created_by"),
                        toInstant(rs.getTimestamp("created_at")),
                        toInstant(rs.getTimestamp("updated_at"))
                )
        );
        return rows.stream().findFirst();
    }

    @Transactional
    public ListResponse create(SaveListRequest req, String username) {
        String status = normalizeStatus(req.status());
        UUID uuid = UUID.randomUUID();
        String refNo = nextReferenceNumber();

        jdbc.update("""
                INSERT INTO inventory_requirement_lists (
                    uuid, reference_number, title, status, notes, created_by
                ) VALUES (
                    :uuid, :refNo, :title, :status, :notes, :username
                )
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("refNo", refNo)
                .addValue("title", req.title().trim())
                .addValue("status", status)
                .addValue("notes", trimOrNull(req.notes()))
                .addValue("username", username));

        Long listId = jdbc.queryForObject(
                "SELECT id FROM inventory_requirement_lists WHERE uuid = :uuid",
                Map.of("uuid", uuid),
                Long.class
        );
        insertItems(listId, req.items());
        return findByUuid(uuid).orElseThrow();
    }

    @Transactional
    public ListResponse update(UUID uuid, SaveListRequest req) {
        String status = normalizeStatus(req.status());
        Long listId = jdbc.queryForObject(
                "SELECT id FROM inventory_requirement_lists WHERE uuid = :uuid",
                Map.of("uuid", uuid),
                Long.class
        );
        jdbc.update("""
                UPDATE inventory_requirement_lists
                SET title = :title,
                    status = :status,
                    notes = :notes,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("title", req.title().trim())
                .addValue("status", status)
                .addValue("notes", trimOrNull(req.notes())));

        jdbc.update("DELETE FROM inventory_requirement_list_items WHERE list_id = :listId", Map.of("listId", listId));
        insertItems(listId, req.items());
        return findByUuid(uuid).orElseThrow();
    }

    @Transactional
    public ListResponse updateStatus(UUID uuid, String rawStatus) {
        String status = normalizeStatus(rawStatus);
        jdbc.update("""
                UPDATE inventory_requirement_lists
                SET status = :status,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("status", status));
        return findByUuid(uuid).orElseThrow();
    }

    public int delete(UUID uuid) {
        return jdbc.update(
                "DELETE FROM inventory_requirement_lists WHERE uuid = :uuid",
                new MapSqlParameterSource("uuid", uuid)
        );
    }

    public Map<String, Object> getBusinessProfile() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM business_profile_settings ORDER BY id ASC LIMIT 1",
                Map.of()
        );
        return rows.isEmpty() ? Map.of("business_name", "Autoparts ERP") : rows.get(0);
    }

    private void insertItems(long listId, List<ItemRequest> items) {
        Set<UUID> seen = new HashSet<>();
        int sortOrder = 0;
        for (ItemRequest item : items) {
            Long productId = null;
            Object currentStock = BigDecimal.ZERO;
            String unitName = "PCS";
            String resolvedPartNo = trimOrNull(item.partNo());
            String resolvedBrandName = trimOrNull(item.brandName());
            String resolvedDescription = trimOrNull(item.description());

            if (item.productUuid() != null) {
                if (!seen.add(item.productUuid())) {
                    throw new IllegalArgumentException("Duplicate product in purchase order: " + item.displayName());
                }
                Map<String, Object> product = jdbc.queryForMap(
                        """
                        SELECT p.id, p.qty, p.unit, p.part_no, p.description, pb.name AS brand_name
                        FROM products p
                        LEFT JOIN product_brands pb ON pb.id = p.brand_id
                        WHERE p.uuid = :uuid
                        """,
                        Map.of("uuid", item.productUuid())
                );
                productId = ((Number) product.get("id")).longValue();
                currentStock = product.get("qty");
                unitName = (String) product.get("unit");
                if (resolvedPartNo == null) {
                    resolvedPartNo = (String) product.get("part_no");
                }
                if (resolvedBrandName == null) {
                    resolvedBrandName = (String) product.get("brand_name");
                }
                if (resolvedDescription == null) {
                    resolvedDescription = (String) product.get("description");
                }
            }

            jdbc.update("""
                    INSERT INTO inventory_requirement_list_items (
                        uuid, list_id, product_id, display_name, brand_name, part_no, description, current_stock,
                        required_qty, unit_name, remarks, sort_order
                    ) VALUES (
                        :uuid, :listId, :productId, :displayName, :brandName, :partNo, :description, :currentStock,
                        :requiredQty, :unitName, :remarks, :sortOrder
                    )
                    """, new MapSqlParameterSource()
                    .addValue("uuid", UUID.randomUUID())
                    .addValue("listId", listId)
                    .addValue("productId", productId)
                    .addValue("displayName", item.displayName().trim())
                    .addValue("brandName", resolvedBrandName)
                    .addValue("partNo", resolvedPartNo)
                    .addValue("description", resolvedDescription)
                    .addValue("currentStock", currentStock)
                    .addValue("requiredQty", item.requiredQty())
                    .addValue("unitName", unitName)
                    .addValue("remarks", trimOrNull(item.remarks()))
                    .addValue("sortOrder", sortOrder++));
        }
    }

    private ListResponse mapList(
            long id,
            UUID uuid,
            String refNo,
            String title,
            String status,
            String notes,
            String createdBy,
            Instant createdAt,
            Instant updatedAt
    ) {
        List<ItemResponse> items = jdbc.query("""
                SELECT i.uuid, p.uuid AS product_uuid, i.display_name, p.name AS original_product_name,
                       p.product_code, COALESCE(i.part_no, p.part_no) AS part_no,
                       COALESCE(i.brand_name, pb.name) AS brand_name,
                       COALESCE(i.description, p.description) AS description,
                       i.current_stock, i.required_qty, i.unit_name, i.remarks
                FROM inventory_requirement_list_items i
                LEFT JOIN products p ON p.id = i.product_id
                LEFT JOIN product_brands pb ON pb.id = p.brand_id
                WHERE i.list_id = :listId
                ORDER BY i.sort_order ASC, i.id ASC
                """, new MapSqlParameterSource("listId", id), (rs, rowNum) -> new ItemResponse(
                rs.getObject("uuid", UUID.class),
                rs.getObject("product_uuid", UUID.class),
                rs.getString("display_name"),
                rs.getString("original_product_name"),
                rs.getString("product_code"),
                rs.getString("part_no"),
                rs.getString("brand_name"),
                rs.getString("description"),
                rs.getBigDecimal("current_stock"),
                rs.getBigDecimal("required_qty"),
                rs.getString("unit_name"),
                rs.getString("remarks")
        ));
        return new ListResponse(uuid, refNo, title, status, notes, createdBy, createdAt, updatedAt, items);
    }

    private String nextReferenceNumber() {
        int year = LocalDate.now().getYear();
        String prefix = "REQ-" + year + "-";
        Long maxSeq = jdbc.queryForObject("""
                SELECT COALESCE(MAX(CAST(SPLIT_PART(reference_number, '-', 3) AS BIGINT)), 0)
                FROM inventory_requirement_lists
                WHERE reference_number LIKE :prefix
                """, Map.of("prefix", prefix + "%"), Long.class);
        return String.format("%s%04d", prefix, (maxSeq != null ? maxSeq : 0L) + 1);
    }

    private static String normalizeStatus(String raw) {
        String s = raw == null ? "DRAFT" : raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(s)) {
            throw new IllegalArgumentException("Invalid purchase order status: " + raw);
        }
        return s;
    }

    private static String trimOrNull(String v) {
        if (v == null) return null;
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }
}
