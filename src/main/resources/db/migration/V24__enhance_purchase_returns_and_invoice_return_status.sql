-- =============================================================================
-- V24: Enhance Purchase Returns & Original Purchase Invoice Return Status
-- =============================================================================

-- 1. Track return status on original purchase invoices
ALTER TABLE purchases
    ADD COLUMN IF NOT EXISTS return_status VARCHAR(30) NOT NULL DEFAULT 'NO_RETURN';

ALTER TABLE purchases
    DROP CONSTRAINT IF EXISTS chk_purchase_return_status;

ALTER TABLE purchases
    ADD CONSTRAINT chk_purchase_return_status CHECK (
        return_status IN ('NO_RETURN', 'PARTIALLY_RETURNED', 'FULLY_RETURNED')
    );

-- Backfill return_status for existing purchases
UPDATE purchases p
SET return_status = CASE
    WHEN COALESCE((
        SELECT SUM(prp.quantity)
        FROM purchase_return_products prp
        JOIN purchase_returns pr ON pr.id = prp.purchase_return_id
        WHERE pr.purchase_id = p.id
    ), 0) <= 0 THEN 'NO_RETURN'
    WHEN NOT EXISTS (
        SELECT 1
        FROM purchase_products pp
        WHERE pp.purchase_id = p.id
          AND pp.quantity > COALESCE((
              SELECT SUM(prp.quantity)
              FROM purchase_return_products prp
              WHERE prp.purchase_product_id = pp.id
          ), 0)
    ) THEN 'FULLY_RETURNED'
    ELSE 'PARTIALLY_RETURNED'
END;

-- 2. Track lifecycle status on purchase_returns
ALTER TABLE purchase_returns
    ADD COLUMN IF NOT EXISTS return_status VARCHAR(30) NOT NULL DEFAULT 'RETURN_AMOUNT_PENDING';

ALTER TABLE purchase_returns
    DROP CONSTRAINT IF EXISTS chk_purchase_return_status;

ALTER TABLE purchase_returns
    ADD CONSTRAINT chk_purchase_return_status CHECK (
        return_status IN (
            'RETURN_CREATED',
            'RETURN_AMOUNT_PENDING',
            'RETURN_AMOUNT_SET',
            'PARTIALLY_REFUNDED',
            'FULLY_REFUNDED',
            'SUPPLIER_CREDITED'
        )
    );

-- Backfill return_status for existing purchase_returns
UPDATE purchase_returns pr
SET return_status = CASE
    WHEN NOT EXISTS (
        SELECT 1 FROM supplier_credits sc WHERE sc.purchase_return_id = pr.id
    ) THEN 'RETURN_AMOUNT_PENDING'
    WHEN COALESCE((
        SELECT SUM(sr.amount)
        FROM supplier_refunds sr
        JOIN supplier_credits sc ON sc.id = sr.supplier_credit_id
        WHERE sc.purchase_return_id = pr.id
    ), 0) >= COALESCE((
        SELECT sc.amount FROM supplier_credits sc WHERE sc.purchase_return_id = pr.id
    ), 0) THEN 'FULLY_REFUNDED'
    WHEN COALESCE((
        SELECT SUM(sca.amount)
        FROM supplier_credit_applications sca
        JOIN supplier_credits sc ON sc.id = sca.supplier_credit_id
        WHERE sc.purchase_return_id = pr.id
    ), 0) >= COALESCE((
        SELECT sc.amount FROM supplier_credits sc WHERE sc.purchase_return_id = pr.id
    ), 0) THEN 'SUPPLIER_CREDITED'
    WHEN COALESCE((
        SELECT SUM(sr.amount)
        FROM supplier_refunds sr
        JOIN supplier_credits sc ON sc.id = sr.supplier_credit_id
        WHERE sc.purchase_return_id = pr.id
    ), 0) > 0
    OR COALESCE((
        SELECT SUM(sca.amount)
        FROM supplier_credit_applications sca
        JOIN supplier_credits sc ON sc.id = sca.supplier_credit_id
        WHERE sc.purchase_return_id = pr.id
    ), 0) > 0 THEN 'PARTIALLY_REFUNDED'
    ELSE 'RETURN_AMOUNT_SET'
END;
