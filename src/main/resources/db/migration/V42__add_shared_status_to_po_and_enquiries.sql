ALTER TABLE inventory_requirement_lists
    DROP CONSTRAINT IF EXISTS chk_req_list_status;

ALTER TABLE inventory_requirement_lists
    ADD CONSTRAINT chk_req_list_status
    CHECK (status IN ('DRAFT', 'READY_TO_PURCHASE', 'SHARED', 'PURCHASED', 'CANCELLED'));

ALTER TABLE new_product_enquiries
    ADD COLUMN IF NOT EXISTS status VARCHAR(30) NOT NULL DEFAULT 'DRAFT';

ALTER TABLE new_product_enquiries
    DROP CONSTRAINT IF EXISTS chk_npe_status;

ALTER TABLE new_product_enquiries
    ADD CONSTRAINT chk_npe_status
    CHECK (status IN ('DRAFT', 'SHARED', 'COMPLETED', 'CANCELLED'));
