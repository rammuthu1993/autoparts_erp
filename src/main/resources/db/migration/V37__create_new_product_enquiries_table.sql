CREATE TABLE IF NOT EXISTS new_product_enquiries (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    reference_number VARCHAR(40) NOT NULL UNIQUE,
    product_name VARCHAR(200) NOT NULL,
    brand_name VARCHAR(120),
    category_name VARCHAR(120),
    notes VARCHAR(2000),
    image_filename VARCHAR(255),
    image_content_type VARCHAR(100),
    image_data BYTEA,
    created_by VARCHAR(150),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_new_product_enquiries_updated
    ON new_product_enquiries (updated_at DESC, id DESC);
