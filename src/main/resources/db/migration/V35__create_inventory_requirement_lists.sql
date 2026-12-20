CREATE TABLE IF NOT EXISTS inventory_requirement_lists (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    reference_number VARCHAR(40) NOT NULL UNIQUE,
    title VARCHAR(200) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    notes VARCHAR(1000),
    created_by VARCHAR(150),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_req_list_status CHECK (status IN ('DRAFT', 'READY_TO_PURCHASE', 'PURCHASED', 'CANCELLED'))
);

CREATE INDEX IF NOT EXISTS idx_inv_req_lists_status_updated
    ON inventory_requirement_lists (status, updated_at DESC);

CREATE TABLE IF NOT EXISTS inventory_requirement_list_items (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    list_id BIGINT NOT NULL REFERENCES inventory_requirement_lists(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    display_name VARCHAR(200) NOT NULL,
    current_stock NUMERIC(12, 3) NOT NULL DEFAULT 0,
    required_qty NUMERIC(12, 3) NOT NULL,
    unit_name VARCHAR(30),
    remarks VARCHAR(500),
    sort_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uq_inv_req_list_product UNIQUE (list_id, product_id),
    CONSTRAINT chk_inv_req_list_qty CHECK (required_qty > 0)
);

CREATE INDEX IF NOT EXISTS idx_inv_req_list_items_list
    ON inventory_requirement_list_items (list_id, sort_order, id);
