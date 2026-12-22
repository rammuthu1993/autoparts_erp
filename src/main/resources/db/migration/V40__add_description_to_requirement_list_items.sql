ALTER TABLE inventory_requirement_list_items
    ADD COLUMN IF NOT EXISTS description VARCHAR(500);
