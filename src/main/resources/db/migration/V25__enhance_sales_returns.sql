-- =============================================================================
-- V25: Enhance Sales Returns (Optional Return Amount, Idempotency & Audit)
-- =============================================================================

ALTER TABLE sales_returns
    DROP CONSTRAINT IF EXISTS chk_sales_return_status;

ALTER TABLE sales_returns
    ADD CONSTRAINT chk_sales_return_status CHECK (
        status IN (
            'ACCEPTED',
            'RETURN_AMOUNT_PENDING',
            'RETURN_AMOUNT_SET',
            'PARTIALLY_REFUNDED',
            'REFUNDED'
        )
    );

ALTER TABLE sales_refunds
    ADD COLUMN IF NOT EXISTS created_by BIGINT
        REFERENCES users(id) ON DELETE RESTRICT;
