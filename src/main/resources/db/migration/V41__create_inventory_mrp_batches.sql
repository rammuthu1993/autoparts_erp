CREATE TABLE IF NOT EXISTS inventory_mrp_batches (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    product_id BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    mrp NUMERIC(12, 2) NOT NULL,
    sales_percentage NUMERIC(6, 2),
    last_supplier_name VARCHAR(200),
    last_purchase_date DATE,
    last_purchase_id BIGINT,
    qty_received NUMERIC(12, 3) NOT NULL DEFAULT 0,
    qty_remaining NUMERIC(12, 3) NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_inv_mrp_batch_product_mrp UNIQUE (product_id, mrp),
    CONSTRAINT chk_inv_mrp_batch_mrp CHECK (mrp > 0),
    CONSTRAINT chk_inv_mrp_batch_qty_rem CHECK (qty_remaining >= 0),
    CONSTRAINT chk_inv_mrp_batch_status CHECK (status IN ('ACTIVE', 'EXHAUSTED', 'INACTIVE'))
);

CREATE INDEX IF NOT EXISTS idx_inv_mrp_batches_active
    ON inventory_mrp_batches (product_id, status, last_purchase_date DESC, id DESC);

-- Backfill active MRP batches from current product stock using FIFO allocation
-- against RECEIVED purchases (newest purchases cover remaining on-hand stock).
DO $$
DECLARE
    prod_rec RECORD;
    pp_rec RECORD;
    to_allocate NUMERIC(12, 3);
    alloc NUMERIC(12, 3);
    resolved_mrp NUMERIC(12, 2);
BEGIN
    FOR prod_rec IN
        SELECT id, qty, selling_price
        FROM products
        WHERE qty > 0
    LOOP
        to_allocate := prod_rec.qty;

        FOR pp_rec IN
            SELECT
                ROUND(COALESCE(
                    pp.mrp,
                    CASE
                        WHEN pp.purchase_percentage > 0 AND pp.purchase_percentage < 100 AND pp.purchase_price > 0
                        THEN pp.purchase_price / (1 - pp.purchase_percentage / 100.0)
                        ELSE prod_rec.selling_price
                    END
                ), 2) AS mrp,
                pp.sales_percentage,
                p.purchase_date,
                p.id AS purchase_id,
                pp.quantity,
                COALESCE(s.supplier_name, 'Supplier') AS supplier_name
            FROM purchase_products pp
            JOIN purchases p ON p.id = pp.purchase_id
            LEFT JOIN suppliers s ON s.id = p.supplier_id
            WHERE pp.product_id = prod_rec.id
              AND p.status = 'RECEIVED'
              AND pp.quantity > 0
            ORDER BY p.purchase_date DESC, p.id DESC, pp.id DESC
        LOOP
            EXIT WHEN to_allocate <= 0;

            resolved_mrp := pp_rec.mrp;
            IF resolved_mrp IS NULL OR resolved_mrp <= 0 THEN
                CONTINUE;
            END IF;

            alloc := LEAST(to_allocate, pp_rec.quantity);
            IF alloc <= 0 THEN
                CONTINUE;
            END IF;

            INSERT INTO inventory_mrp_batches (
                uuid, product_id, mrp, sales_percentage, last_supplier_name,
                last_purchase_date, last_purchase_id, qty_received, qty_remaining, status
            ) VALUES (
                gen_random_uuid(), prod_rec.id, resolved_mrp, pp_rec.sales_percentage,
                pp_rec.supplier_name, pp_rec.purchase_date, pp_rec.purchase_id,
                pp_rec.quantity, alloc, 'ACTIVE'
            )
            ON CONFLICT (product_id, mrp) DO UPDATE SET
                qty_received = inventory_mrp_batches.qty_received + EXCLUDED.qty_received,
                qty_remaining = inventory_mrp_batches.qty_remaining + EXCLUDED.qty_remaining,
                sales_percentage = COALESCE(inventory_mrp_batches.sales_percentage, EXCLUDED.sales_percentage),
                last_supplier_name = COALESCE(inventory_mrp_batches.last_supplier_name, EXCLUDED.last_supplier_name),
                last_purchase_date = GREATEST(inventory_mrp_batches.last_purchase_date, EXCLUDED.last_purchase_date),
                status = 'ACTIVE',
                updated_at = CURRENT_TIMESTAMP;

            to_allocate := to_allocate - alloc;
        END LOOP;

        -- If product has stock not covered by RECEIVED purchases (e.g. opening stock / manual adjustment)
        IF to_allocate > 0 AND prod_rec.selling_price IS NOT NULL AND prod_rec.selling_price > 0 THEN
            INSERT INTO inventory_mrp_batches (
                uuid, product_id, mrp, last_supplier_name,
                qty_received, qty_remaining, status
            ) VALUES (
                gen_random_uuid(), prod_rec.id, ROUND(prod_rec.selling_price, 2), 'Opening / Current Stock',
                to_allocate, to_allocate, 'ACTIVE'
            )
            ON CONFLICT (product_id, mrp) DO UPDATE SET
                qty_received = inventory_mrp_batches.qty_received + EXCLUDED.qty_received,
                qty_remaining = inventory_mrp_batches.qty_remaining + EXCLUDED.qty_remaining,
                status = 'ACTIVE',
                updated_at = CURRENT_TIMESTAMP;
        END IF;
    END LOOP;
END $$;
