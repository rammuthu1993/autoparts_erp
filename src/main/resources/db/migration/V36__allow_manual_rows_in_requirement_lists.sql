ALTER TABLE inventory_requirement_list_items
    DROP CONSTRAINT IF EXISTS uq_inv_req_list_product;

ALTER TABLE inventory_requirement_list_items
    ALTER COLUMN product_id DROP NOT NULL;

ALTER TABLE inventory_requirement_list_items
    ADD COLUMN IF NOT EXISTS part_no VARCHAR(100);
