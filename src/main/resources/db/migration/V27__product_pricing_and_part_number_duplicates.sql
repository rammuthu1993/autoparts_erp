-- Product Pricing (MRP, Purchase %, Sales %), Supplier-Specific Pricing, and Allow Duplicate Part Numbers

-- 1. Allow duplicate part numbers on products while keeping product_code and uuid unique
ALTER TABLE products DROP CONSTRAINT IF EXISTS products_part_no_key;
CREATE INDEX IF NOT EXISTS idx_products_part_no ON products (part_no);

-- 2. Add purchase_percentage and sales_percentage to products
ALTER TABLE products
    ADD COLUMN IF NOT EXISTS purchase_percentage NUMERIC(7, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS sales_percentage NUMERIC(7, 2) NOT NULL DEFAULT 0;

-- Backfill existing products safely without altering historical selling_price
UPDATE products
SET purchase_percentage = CASE
        WHEN selling_price > 0 THEN ROUND(((selling_price - purchase_price) / selling_price) * 100, 2)
        ELSE 0
    END,
    sales_percentage = CASE
        WHEN selling_price > 0 THEN ROUND((((selling_price - purchase_price) / selling_price) * 100) / 2, 2)
        ELSE 0
    END;

-- 3. Supplier-specific product pricing table
CREATE TABLE IF NOT EXISTS product_supplier_pricing (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    supplier_id BIGINT NOT NULL REFERENCES suppliers(id) ON DELETE CASCADE,
    purchase_rate NUMERIC(12, 2) NOT NULL CHECK (purchase_rate >= 0),
    purchase_percentage NUMERIC(7, 2) NOT NULL DEFAULT 0,
    sales_percentage NUMERIC(7, 2) NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    last_purchase_id BIGINT REFERENCES purchases(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_product_supplier_pricing UNIQUE (product_id, supplier_id)
);

CREATE INDEX IF NOT EXISTS idx_psp_product_active ON product_supplier_pricing (product_id, active);
CREATE INDEX IF NOT EXISTS idx_psp_supplier ON product_supplier_pricing (supplier_id);

-- 4. Add purchase_percentage and sales_percentage to purchase_products
ALTER TABLE purchase_products
    ADD COLUMN IF NOT EXISTS purchase_percentage NUMERIC(7, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS sales_percentage NUMERIC(7, 2) NOT NULL DEFAULT 0;
