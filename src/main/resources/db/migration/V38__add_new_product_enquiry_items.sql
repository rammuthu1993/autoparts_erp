ALTER TABLE new_product_enquiries
    ALTER COLUMN product_name DROP NOT NULL;

ALTER TABLE new_product_enquiries
    ADD COLUMN IF NOT EXISTS title VARCHAR(200);

CREATE TABLE IF NOT EXISTS new_product_enquiry_items (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    enquiry_id BIGINT NOT NULL REFERENCES new_product_enquiries(id) ON DELETE CASCADE,
    product_name VARCHAR(200) NOT NULL,
    brand_name VARCHAR(120),
    category_name VARCHAR(120),
    notes VARCHAR(1000),
    image_filename VARCHAR(255),
    image_content_type VARCHAR(100),
    image_data BYTEA,
    sort_order INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_npe_items_enquiry
    ON new_product_enquiry_items (enquiry_id, sort_order, id);
