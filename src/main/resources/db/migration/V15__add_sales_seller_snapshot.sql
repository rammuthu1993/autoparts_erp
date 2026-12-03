-- =============================================================================
-- V14: Sales Seller Profile Snapshot for Historical Invoice Consistency
-- =============================================================================

ALTER TABLE sales
    ADD COLUMN IF NOT EXISTS seller_business_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS seller_legal_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS seller_gstin VARCHAR(15),
    ADD COLUMN IF NOT EXISTS seller_pan VARCHAR(10),
    ADD COLUMN IF NOT EXISTS seller_registered_address VARCHAR(500),
    ADD COLUMN IF NOT EXISTS seller_shop_address VARCHAR(500),
    ADD COLUMN IF NOT EXISTS seller_city VARCHAR(100),
    ADD COLUMN IF NOT EXISTS seller_state VARCHAR(100),
    ADD COLUMN IF NOT EXISTS seller_state_code VARCHAR(10),
    ADD COLUMN IF NOT EXISTS seller_pincode VARCHAR(10),
    ADD COLUMN IF NOT EXISTS seller_phone VARCHAR(20),
    ADD COLUMN IF NOT EXISTS seller_email VARCHAR(150),
    ADD COLUMN IF NOT EXISTS seller_logo_url VARCHAR(500),
    ADD COLUMN IF NOT EXISTS seller_snapshot_at TIMESTAMPTZ;
