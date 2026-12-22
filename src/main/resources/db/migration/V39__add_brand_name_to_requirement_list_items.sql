ALTER TABLE inventory_requirement_list_items
    ADD COLUMN IF NOT EXISTS brand_name VARCHAR(120);
