package com.autoparts.erp.inventory.repository;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.inventory.dto.NewProductEnquiryDtos.*;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Repository
public class NewProductEnquiryRepository {

    private static final Set<String> VALID_STATUSES = Set.of("DRAFT", "SHARED", "COMPLETED", "CANCELLED");

    private final NamedParameterJdbcTemplate jdbc;

    public NewProductEnquiryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public PageResponse<Response> listPaged(String search, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("limit", safeSize)
                .addValue("offset", safePage * safeSize);

        StringBuilder where = new StringBuilder("WHERE 1=1");
        if (search != null && !search.isBlank()) {
            where.append("""
                 AND (
                    LOWER(COALESCE(e.title, e.product_name, '')) LIKE :pattern
                    OR LOWER(e.reference_number) LIKE :pattern
                    OR EXISTS (
                        SELECT 1 FROM new_product_enquiry_items i
                        WHERE i.enquiry_id = e.id
                          AND (LOWER(i.product_name) LIKE :pattern
                               OR LOWER(COALESCE(i.part_no, '')) LIKE :pattern
                               OR LOWER(COALESCE(i.brand_name, '')) LIKE :pattern
                               OR LOWER(COALESCE(i.category_name, '')) LIKE :pattern)
                    )
                 )""");
            params.addValue("pattern", "%" + search.trim().toLowerCase() + "%");
        }

        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM new_product_enquiries e " + where, params, Long.class);
        List<Response> rows = jdbc.query(
                "SELECT e.* FROM new_product_enquiries e " + where + " ORDER BY e.updated_at DESC, e.id DESC LIMIT :limit OFFSET :offset",
                params,
                (rs, rowNum) -> mapEnquiry(
                        rs.getLong("id"),
                        rs.getObject("uuid", UUID.class),
                        rs.getString("reference_number"),
                        firstNonBlank(rs.getString("title"), rs.getString("product_name"), "New Product Enquiry"),
                        rs.getString("status"),
                        rs.getString("notes"),
                        rs.getString("created_by"),
                        toInstant(rs.getTimestamp("created_at")),
                        toInstant(rs.getTimestamp("updated_at"))
                )
        );
        return PageResponse.of(rows, safePage, safeSize, total != null ? total : 0L);
    }

    public Optional<Response> findByUuid(UUID uuid) {
        List<Response> rows = jdbc.query(
                "SELECT * FROM new_product_enquiries WHERE uuid = :uuid",
                new MapSqlParameterSource("uuid", uuid),
                (rs, rowNum) -> mapEnquiry(
                        rs.getLong("id"),
                        rs.getObject("uuid", UUID.class),
                        rs.getString("reference_number"),
                        firstNonBlank(rs.getString("title"), rs.getString("product_name"), "New Product Enquiry"),
                        rs.getString("status"),
                        rs.getString("notes"),
                        rs.getString("created_by"),
                        toInstant(rs.getTimestamp("created_at")),
                        toInstant(rs.getTimestamp("updated_at"))
                )
        );
        return rows.stream().findFirst();
    }

    public Optional<ImagePayload> findItemImageByUuid(UUID itemUuid) {
        List<ImagePayload> rows = jdbc.query(
                "SELECT image_filename, image_content_type, image_data FROM new_product_enquiry_items WHERE uuid = :uuid AND image_data IS NOT NULL",
                new MapSqlParameterSource("uuid", itemUuid),
                (rs, rowNum) -> new ImagePayload(
                        rs.getString("image_filename"),
                        rs.getString("image_content_type"),
                        rs.getBytes("image_data")
                )
        );
        return rows.stream().findFirst();
    }

    public Map<UUID, byte[]> findAllImagesForEnquiry(UUID enquiryUuid) {
        Map<UUID, byte[]> map = new HashMap<>();
        jdbc.query("""
                SELECT i.uuid, i.image_data
                FROM new_product_enquiry_items i
                JOIN new_product_enquiries e ON e.id = i.enquiry_id
                WHERE e.uuid = :uuid AND i.image_data IS NOT NULL
                """, new MapSqlParameterSource("uuid", enquiryUuid), rs -> {
            map.put(rs.getObject("uuid", UUID.class), rs.getBytes("image_data"));
        });
        return map;
    }

    @Transactional
    public Response create(
            SaveEnquiryMetadata meta,
            Map<String, ImagePayload> uploadedImages,
            String username
    ) {
        UUID uuid = UUID.randomUUID();
        String refNo = nextReferenceNumber();
        String title = firstNonBlank(meta.title(), "New Product Enquiry", "New Product Enquiry");

        jdbc.update("""
                INSERT INTO new_product_enquiries (
                    uuid, reference_number, title, product_name, notes, created_by
                ) VALUES (
                    :uuid, :refNo, :title, :title, :notes, :username
                )
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("refNo", refNo)
                .addValue("title", title)
                .addValue("notes", trimOrNull(meta.notes()))
                .addValue("username", username));

        Long enquiryId = jdbc.queryForObject(
                "SELECT id FROM new_product_enquiries WHERE uuid = :uuid",
                Map.of("uuid", uuid),
                Long.class
        );
        replaceItems(enquiryId, meta.items(), uploadedImages, Map.of());
        return findByUuid(uuid).orElseThrow();
    }

    @Transactional
    public Response update(
            UUID uuid,
            SaveEnquiryMetadata meta,
            Map<String, ImagePayload> uploadedImages
    ) {
        Long enquiryId = jdbc.queryForObject(
                "SELECT id FROM new_product_enquiries WHERE uuid = :uuid",
                Map.of("uuid", uuid),
                Long.class
        );
        // Preserve existing images before replacing rows
        Map<UUID, ImagePayload> existingImages = new HashMap<>();
        jdbc.query(
                "SELECT uuid, image_filename, image_content_type, image_data FROM new_product_enquiry_items WHERE enquiry_id = :enquiryId AND image_data IS NOT NULL",
                Map.of("enquiryId", enquiryId),
                rs -> {
                    existingImages.put(
                            rs.getObject("uuid", UUID.class),
                            new ImagePayload(
                                    rs.getString("image_filename"),
                                    rs.getString("image_content_type"),
                                    rs.getBytes("image_data")
                            )
                    );
                }
        );

        String title = firstNonBlank(meta.title(), "New Product Enquiry", "New Product Enquiry");
        jdbc.update("""
                UPDATE new_product_enquiries
                SET title = :title,
                    product_name = :title,
                    notes = :notes,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("title", title)
                .addValue("notes", trimOrNull(meta.notes())));

        jdbc.update("DELETE FROM new_product_enquiry_items WHERE enquiry_id = :enquiryId", Map.of("enquiryId", enquiryId));
        replaceItems(enquiryId, meta.items(), uploadedImages, existingImages);
        return findByUuid(uuid).orElseThrow();
    }

    @Transactional
    public Response updateStatus(UUID uuid, String rawStatus) {
        String status = normalizeStatus(rawStatus);
        jdbc.update("""
                UPDATE new_product_enquiries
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
                "DELETE FROM new_product_enquiries WHERE uuid = :uuid",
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

    private void replaceItems(
            long enquiryId,
            List<SaveItemMetadata> items,
            Map<String, ImagePayload> uploadedImages,
            Map<UUID, ImagePayload> existingImages
    ) {
        int sortOrder = 0;
        for (SaveItemMetadata item : items) {
            ImagePayload img = uploadedImages.get(item.key());
            if (img == null && !item.clearImage() && item.existingItemUuid() != null) {
                img = existingImages.get(item.existingItemUuid());
            }
            UUID itemUuid = item.existingItemUuid() != null ? item.existingItemUuid() : UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO new_product_enquiry_items (
                        uuid, enquiry_id, part_no, product_name, brand_name, category_name, notes,
                        image_filename, image_content_type, image_data, sort_order
                    ) VALUES (
                        :uuid, :enquiryId, :partNo, :productName, :brandName, :categoryName, :notes,
                        :imageFilename, :imageContentType, :imageData, :sortOrder
                    )
                    """, new MapSqlParameterSource()
                    .addValue("uuid", itemUuid)
                    .addValue("enquiryId", enquiryId)
                    .addValue("partNo", trimOrNull(item.partNo()))
                    .addValue("productName", item.productName().trim())
                    .addValue("brandName", trimOrNull(item.brandName()))
                    .addValue("categoryName", trimOrNull(item.categoryName()))
                    .addValue("notes", trimOrNull(item.notes()))
                    .addValue("imageFilename", img != null ? img.filename() : null)
                    .addValue("imageContentType", img != null ? img.contentType() : null)
                    .addValue("imageData", img != null ? img.data() : null)
                    .addValue("sortOrder", sortOrder++));
        }
    }

    private Response mapEnquiry(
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
                SELECT uuid, part_no, product_name, brand_name, category_name, notes,
                       (image_data IS NOT NULL) AS has_image, image_filename, image_content_type
                FROM new_product_enquiry_items
                WHERE enquiry_id = :enquiryId
                ORDER BY sort_order ASC, id ASC
                """, new MapSqlParameterSource("enquiryId", id), (rs, rowNum) -> new ItemResponse(
                rs.getObject("uuid", UUID.class),
                rs.getString("part_no"),
                rs.getString("product_name"),
                rs.getString("brand_name"),
                rs.getString("category_name"),
                rs.getString("notes"),
                rs.getBoolean("has_image"),
                rs.getString("image_filename"),
                rs.getString("image_content_type")
        ));
        return new Response(uuid, refNo, title, status != null ? status : "DRAFT", notes, createdBy, createdAt, updatedAt, items);
    }

    private String nextReferenceNumber() {
        int year = LocalDate.now().getYear();
        String prefix = "NPE-" + year + "-";
        Long maxSeq = jdbc.queryForObject("""
                SELECT COALESCE(MAX(CAST(SPLIT_PART(reference_number, '-', 3) AS BIGINT)), 0)
                FROM new_product_enquiries
                WHERE reference_number LIKE :prefix
                """, Map.of("prefix", prefix + "%"), Long.class);
        return String.format("%s%04d", prefix, (maxSeq != null ? maxSeq : 0L) + 1);
    }

    private static String firstNonBlank(String a, String b, String fallback) {
        if (a != null && !a.isBlank()) return a.trim();
        if (b != null && !b.isBlank()) return b.trim();
        return fallback;
    }

    private static String trimOrNull(String v) {
        if (v == null) return null;
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }

    private static String normalizeStatus(String raw) {
        String s = raw == null ? "DRAFT" : raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(s)) {
            throw new IllegalArgumentException("Invalid enquiry status: " + raw);
        }
        return s;
    }

    public record ImagePayload(String filename, String contentType, byte[] data) {}
}
