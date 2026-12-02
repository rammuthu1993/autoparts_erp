-- =============================================================================
-- V10: Catalog Search, Trigram (GIN) & Performance Indexes
-- =============================================================================

-- Exact & Case-Insensitive B-tree Indexes
CREATE INDEX IF NOT EXISTS idx_products_part_no_lower
    ON products (LOWER(part_no));

CREATE INDEX IF NOT EXISTS idx_products_product_code_lower
    ON products (LOWER(product_code));

CREATE INDEX IF NOT EXISTS idx_products_barcode
    ON products (barcode)
    WHERE barcode IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_customers_code_lower
    ON customers (LOWER(customer_code));

-- Accelerated Substring Search Indexes via pg_trgm (GIN)
CREATE INDEX IF NOT EXISTS idx_products_name_trgm
    ON products USING gin (LOWER(name) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_products_part_no_trgm
    ON products USING gin (LOWER(part_no) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_products_product_code_trgm
    ON products USING gin (LOWER(product_code) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_customers_name_trgm
    ON customers USING gin (LOWER(customer_name) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_customers_code_trgm
    ON customers USING gin (LOWER(customer_code) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_customers_phone_trgm
    ON customers USING gin (phone gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_suppliers_name_trgm
    ON suppliers USING gin (LOWER(supplier_name) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_suppliers_contact_trgm
    ON suppliers USING gin (LOWER(contact_person) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_suppliers_phone_trgm
    ON suppliers USING gin (phone gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_suppliers_gstin_trgm
    ON suppliers USING gin (gstin gin_trgm_ops);
