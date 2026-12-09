package com.autoparts.erp.product.repositoryimpl;

import com.autoparts.erp.product.model.Product;
import com.autoparts.erp.product.repository.ProductRepository;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ProductRepositoryImpl implements ProductRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public ProductRepositoryImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<Product> rowMapper = (rs, rowNum) ->
            new Product(
                    rs.getLong("id"),
                    rs.getObject("uuid", UUID.class),
                    rs.getString("product_code"),
                    rs.getString("part_no"),
                    rs.getString("name"),
                    rs.getString("description"),
                    rs.getLong("category_id"),
                    rs.getString("category_name"),
                    rs.getLong("brand_id"),
                    rs.getString("brand_name"),
                    rs.getBigDecimal("purchase_price"),
                    rs.getBigDecimal("selling_price"),
                    rs.getBigDecimal("purchase_percentage") != null ? rs.getBigDecimal("purchase_percentage") : BigDecimal.ZERO,
                    rs.getBigDecimal("sales_percentage") != null ? rs.getBigDecimal("sales_percentage") : BigDecimal.ZERO,
                    rs.getInt("qty"),
                    rs.getBigDecimal("minimum_stock"),
                    rs.getString("unit"),
                    rs.getString("barcode"),
                    rs.getString("barcode_type"),
                    rs.getBoolean("active"),
                    rs.getObject("created_at", java.time.OffsetDateTime.class),
                    rs.getObject("updated_at", java.time.OffsetDateTime.class),
                    rs.getObject("tax_rate_uuid", UUID.class),
                    rs.getString("tax_name"),
                    rs.getString("hsn_code"),
                    rs.getBigDecimal("gst_rate"),
                    rs.getBigDecimal("cgst_rate"),
                    rs.getBigDecimal("sgst_rate"),
                    rs.getBigDecimal("igst_rate"),
                    rs.getObject("tax_effective_from", java.time.LocalDate.class),
                    rs.getObject("tax_effective_to", java.time.LocalDate.class)
            );

    private static final String SELECT_PRODUCT = """
            SELECT p.id, p.uuid, p.product_code, p.part_no,
                   p.name, p.description,
                   p.category_id, c.name AS category_name,
                   p.brand_id, b.name AS brand_name,
                   p.purchase_price, p.selling_price, p.purchase_percentage, p.sales_percentage,
                   p.qty, p.minimum_stock, p.unit,
                   p.barcode, p.barcode_type,
                   p.active, p.created_at, p.updated_at,
                   tax.tax_rate_uuid, tax.tax_name, tax.hsn_code,
                   tax.gst_rate, tax.cgst_rate, tax.sgst_rate, tax.igst_rate,
                   tax.tax_effective_from, tax.tax_effective_to
            FROM products p
            JOIN product_categories c ON c.id = p.category_id
            JOIN product_brands b ON b.id = p.brand_id
            LEFT JOIN LATERAL (
                SELECT tr.uuid AS tax_rate_uuid,
                       tr.tax_name,
                       ptm.hsn_code,
                       tr.gst_rate,
                       tr.cgst_rate,
                       tr.sgst_rate,
                       tr.igst_rate,
                       ptm.effective_from AS tax_effective_from,
                       ptm.effective_to AS tax_effective_to
                FROM product_tax_mapping ptm
                JOIN tax_rates tr ON tr.id = ptm.tax_rate_id
                WHERE ptm.product_id = p.id
                  AND ptm.effective_from <= CURRENT_DATE
                  AND (ptm.effective_to IS NULL OR ptm.effective_to > CURRENT_DATE)
                  AND tr.active = TRUE
                  AND tr.effective_from <= CURRENT_DATE
                  AND (tr.effective_to IS NULL OR tr.effective_to > CURRENT_DATE)
                ORDER BY ptm.effective_from DESC, ptm.id DESC
                LIMIT 1
            ) tax ON TRUE
            """;

    @Override
    public long nextProductCodeNumber() {
        Long number = jdbcTemplate.queryForObject(
                "SELECT nextval('product_code_seq')", new MapSqlParameterSource(), Long.class);
        if (number == null) {
            throw new IllegalStateException("Could not generate product code number");
        }
        return number;
    }

    @Override
    public boolean categoryExistsAndActive(Long categoryId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM product_categories
                    WHERE id = :categoryId AND active = TRUE
                )
                """, new MapSqlParameterSource("categoryId", categoryId), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean brandExistsAndActive(Long brandId) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM product_brands
                    WHERE id = :brandId AND active = TRUE
                )
                """, new MapSqlParameterSource("brandId", brandId), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public Product create(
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
    ) {
        String sql = """
                INSERT INTO products (
                    uuid, product_code, part_no, name, description,
                    category_id, brand_id,
                    purchase_price, selling_price, purchase_percentage, sales_percentage, qty, minimum_stock, unit,
                    barcode, barcode_type
                )
                VALUES (
                    :uuid, :productCode, :partNo, :name, :description,
                    :categoryId, :brandId,
                    :purchasePrice, :sellingPrice, :purchasePercentage, :salesPercentage, :qty, :minimumStock, :unit,
                    :barcode, :barcodeType
                )
                RETURNING id
                """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("productCode", productCode)
                .addValue("partNo", partNo)
                .addValue("name", name)
                .addValue("description", description)
                .addValue("categoryId", categoryId)
                .addValue("brandId", brandId)
                .addValue("purchasePrice", purchasePrice)
                .addValue("sellingPrice", sellingPrice)
                .addValue("purchasePercentage", computePurchasePct(purchasePrice, sellingPrice))
                .addValue("salesPercentage", computeSalesPct(purchasePrice, sellingPrice))
                .addValue("qty", qty != null ? qty : BigDecimal.ZERO)
                .addValue("minimumStock", minimumStock)
                .addValue("unit", unit)
                .addValue("barcode", barcode)
                .addValue("barcodeType", barcodeType);

        Long id = jdbcTemplate.queryForObject(
                sql,
                params,
                Long.class
        );

        if (id == null) {
            throw new IllegalStateException("Product was not created");
        }

        return findByUuid(uuid)
                .orElseThrow(() -> new IllegalStateException(
                        "Created product could not be retrieved"));
    }

    private static final Map<String, String> SORT_ALLOWLIST = Map.of(
            "id", "p.id",
            "name", "p.name",
            "productCode", "p.product_code",
            "partNo", "p.part_no",
            "sellingPrice", "p.selling_price",
            "purchasePrice", "p.purchase_price",
            "qty", "p.qty",
            "createdAt", "p.created_at"
    );

    @Override
    public List<Product> findAll() {
        return jdbcTemplate.query(
                SELECT_PRODUCT + " ORDER BY p.id DESC LIMIT 501",
                new MapSqlParameterSource(),
                rowMapper
        );
    }

    @Override
    public List<Product> findPaged(
            int offset,
            int limit,
            String search,
            Long categoryId,
            Long brandId,
            String sortBy,
            String sortDir
    ) {
        StringBuilder sql = new StringBuilder(SELECT_PRODUCT).append(" WHERE p.active = TRUE ");
        MapSqlParameterSource params = new MapSqlParameterSource();

        applyProductFilters(sql, params, search, categoryId, brandId);

        String sortColumn = SORT_ALLOWLIST.getOrDefault(sortBy, "p.id");
        String direction = "ASC".equalsIgnoreCase(sortDir) ? "ASC" : "DESC";
        sql.append(" ORDER BY ").append(sortColumn).append(" ").append(direction);
        if (!"p.id".equals(sortColumn)) {
            sql.append(", p.id DESC");
        }
        sql.append(" LIMIT :limit OFFSET :offset");

        params.addValue("limit", Math.max(1, Math.min(limit, 100)));
        params.addValue("offset", Math.max(0, offset));

        return jdbcTemplate.query(sql.toString(), params, rowMapper);
    }

    @Override
    public long countPaged(String search, Long categoryId, Long brandId) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM products p " +
                "LEFT JOIN product_brands b ON b.id = p.brand_id " +
                "WHERE p.active = TRUE "
        );
        MapSqlParameterSource params = new MapSqlParameterSource();

        applyProductFilters(sql, params, search, categoryId, brandId);

        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count != null ? count : 0L;
    }

    private void applyProductFilters(
            StringBuilder sql,
            MapSqlParameterSource params,
            String search,
            Long categoryId,
            Long brandId
    ) {
        if (categoryId != null) {
            sql.append(" AND p.category_id = :categoryId ");
            params.addValue("categoryId", categoryId);
        }
        if (brandId != null) {
            sql.append(" AND p.brand_id = :brandId ");
            params.addValue("brandId", brandId);
        }
        if (search != null && !search.isBlank()) {
            sql.append("""
                 AND (
                     LOWER(p.name) LIKE :searchPattern
                     OR LOWER(p.part_no) LIKE :searchPattern
                     OR LOWER(p.product_code) LIKE :searchPattern
                     OR p.barcode = :exactSearch
                     OR LOWER(b.name) LIKE :searchPattern
                 )
            """);
            String trimmed = search.trim();
            params.addValue("searchPattern", "%" + trimmed.toLowerCase(Locale.ROOT) + "%");
            params.addValue("exactSearch", trimmed);
        }
    }

    @Override
    public Optional<Product> findActiveByBarcode(String barcode) {
        return jdbcTemplate.query(
                SELECT_PRODUCT + """
                        WHERE p.active = TRUE
                          AND LOWER(BTRIM(p.barcode)) = LOWER(:barcode)
                        """,
                new MapSqlParameterSource("barcode", barcode.trim()),
                rowMapper
        ).stream().findFirst();
    }

    @Override
    public Optional<Product> findByUuid(UUID uuid) {
        return jdbcTemplate.query(
                SELECT_PRODUCT + " WHERE p.uuid = :uuid",
                new MapSqlParameterSource("uuid", uuid),
                rowMapper
        ).stream().findFirst();
    }

    @Override
    public boolean update(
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
    ) {
        String sql = """
                UPDATE products
                SET product_code = :productCode,
                    part_no = :partNo,
                    name = :name,
                    description = :description,
                    category_id = :categoryId,
                    brand_id = :brandId,
                    purchase_price = :purchasePrice,
                    selling_price = :sellingPrice,
                    purchase_percentage = :purchasePercentage,
                    sales_percentage = :salesPercentage,
                    minimum_stock = :minimumStock,
                    unit = :unit,
                    barcode = :barcode,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                  AND active = TRUE
                """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("productCode", productCode)
                .addValue("partNo", partNo)
                .addValue("name", name)
                .addValue("description", description)
                .addValue("categoryId", categoryId)
                .addValue("brandId", brandId)
                .addValue("purchasePrice", purchasePrice)
                .addValue("sellingPrice", sellingPrice)
                .addValue("purchasePercentage", computePurchasePct(purchasePrice, sellingPrice))
                .addValue("salesPercentage", computeSalesPct(purchasePrice, sellingPrice))
                .addValue("minimumStock", minimumStock)
                .addValue("unit", unit)
                .addValue("barcode", barcode)
                .addValue("uuid", uuid);

        return jdbcTemplate.update(sql, params) > 0;
    }

    @Override
    public boolean deactivate(UUID uuid) {
        return jdbcTemplate.update("""
                UPDATE products
                SET active = FALSE,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                  AND active = TRUE
                """, new MapSqlParameterSource("uuid", uuid)) > 0;
    }

    @Override
    public boolean existsByName(String name) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM products WHERE LOWER(name) = LOWER(:name)
                )
                """, new MapSqlParameterSource("name", name), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean existsByPartNo(String partNo) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM products WHERE part_no = :partNo
                )
                """, new MapSqlParameterSource("partNo", partNo), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean existsByProductCode(String productCode) {
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM products WHERE LOWER(product_code) = LOWER(:productCode)
                )
                """, new MapSqlParameterSource("productCode", productCode), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean existsByProductCodeExcludingUuid(String productCode, UUID uuid) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("productCode", productCode)
                .addValue("uuid", uuid);
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM products WHERE LOWER(product_code) = LOWER(:productCode) AND uuid <> :uuid
                )
                """, params, Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean existsByBarcodeExcludingUuid(String barcode, UUID uuid) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("barcode", barcode)
                .addValue("uuid", uuid);
        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM products WHERE LOWER(barcode) = LOWER(:barcode) AND uuid <> :uuid
                )
                """, params, Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean existsByNameExcludingUuid(String name, UUID uuid) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("name", name)
                .addValue("uuid", uuid);

        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM products
                    WHERE LOWER(name) = LOWER(:name)
                      AND uuid <> :uuid
                )
                """, params, Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean existsByPartNoExcludingUuid(String partNo, UUID uuid) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("partNo", partNo)
                .addValue("uuid", uuid);

        Boolean exists = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM products
                    WHERE part_no = :partNo
                      AND uuid <> :uuid
                )
                """, params, Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public void lockProductForPricingUpdate(Long productId) {
        jdbcTemplate.query(
            "SELECT id FROM products WHERE id = :productId FOR UPDATE",
            new MapSqlParameterSource("productId", productId),
            rs -> {}
        );
    }


    @Override
    public void updatePricingPercentages(Long productId, BigDecimal purchasePercentage, BigDecimal salesPercentage) {
        jdbcTemplate.update(
            "UPDATE products SET purchase_percentage = :purchasePercentage, sales_percentage = :salesPercentage, updated_at = CURRENT_TIMESTAMP WHERE id = :productId",
            new MapSqlParameterSource()
                .addValue("productId", productId)
                .addValue("purchasePercentage", purchasePercentage)
                .addValue("salesPercentage", salesPercentage)
        );
    }

    @Override
    public void updateSalesPercentage(Long productId, BigDecimal salesPercentage) {
        jdbcTemplate.update(
            "UPDATE products SET sales_percentage = :salesPercentage, updated_at = CURRENT_TIMESTAMP WHERE id = :productId",
            new MapSqlParameterSource()
                .addValue("salesPercentage", salesPercentage)
                .addValue("productId", productId)
        );
    }

    private BigDecimal computePurchasePct(BigDecimal purchasePrice, BigDecimal mrp) {
        if (mrp == null || mrp.compareTo(BigDecimal.ZERO) <= 0 || purchasePrice == null) {
            return BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);
        }
        return mrp.subtract(purchasePrice)
            .divide(mrp, 6, java.math.RoundingMode.HALF_UP)
            .multiply(BigDecimal.valueOf(100))
            .setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private BigDecimal computeSalesPct(BigDecimal purchasePrice, BigDecimal mrp) {
        return computePurchasePct(purchasePrice, mrp)
            .divide(BigDecimal.valueOf(2), 2, java.math.RoundingMode.HALF_UP);
    }
}
