ALTER TABLE inventory_mrp_batches
    ADD COLUMN IF NOT EXISTS purchase_price NUMERIC(12, 2);

-- Backfill purchase_price on existing batches from the linked purchase line
-- when available, falling back to the product's current purchase_price.
UPDATE inventory_mrp_batches b
SET purchase_price = COALESCE(
    (
        SELECT pp.purchase_price
        FROM purchase_products pp
        WHERE pp.purchase_id = b.last_purchase_id
          AND pp.product_id = b.product_id
        ORDER BY pp.id DESC
        LIMIT 1
    ),
    (
        SELECT p.purchase_price
        FROM products p
        WHERE p.id = b.product_id
    )
)
WHERE b.purchase_price IS NULL;
