-- =============================================================================
-- V5: Sales, Sales Statuses, Payments, Returns, Refunds & Cancellations
-- =============================================================================

-- 1. SALES STATUS MASTERS
CREATE TABLE sales_statuses (
    code VARCHAR(20) PRIMARY KEY,
    label VARCHAR(50) NOT NULL UNIQUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_sales_statuses_active_order ON sales_statuses (active, sort_order);

CREATE TABLE sales_payment_statuses (
    code VARCHAR(30) PRIMARY KEY,
    label VARCHAR(50) NOT NULL UNIQUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_sales_payment_statuses_active_order ON sales_payment_statuses (active, sort_order);

-- 2. SALES INVOICE COUNTERS
CREATE TABLE sales_invoice_counters (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_prefix VARCHAR(25) NOT NULL UNIQUE,
    last_number BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sales_invoice_counter_last_number CHECK (last_number >= 0)
);

CREATE INDEX idx_sales_invoice_counters_prefix ON sales_invoice_counters (invoice_prefix);

-- 3. SALES
CREATE TABLE sales (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    invoice_number VARCHAR(50) NOT NULL UNIQUE,
    customer_id BIGINT
        REFERENCES customers(id) ON DELETE RESTRICT,
    customer_name VARCHAR(200),
    customer_phone VARCHAR(20),
    customer_gstin VARCHAR(15),
    supply_type VARCHAR(20) NOT NULL DEFAULT 'INTRA_STATE',
    place_of_supply VARCHAR(100),
    billing_address TEXT,
    shipping_address TEXT,
    customer_reference VARCHAR(100),
    payment_terms VARCHAR(100),
    due_date DATE,
    sale_date DATE NOT NULL DEFAULT CURRENT_DATE,
    subtotal NUMERIC(14, 2) NOT NULL DEFAULT 0,
    discount_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    taxable_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    igst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_tax_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    round_off_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    grand_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    paid_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    balance_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    payment_status VARCHAR(20) NOT NULL DEFAULT 'UNPAID',
    cancellation_reason VARCHAR(500),
    notes VARCHAR(1000),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_sales_status_code FOREIGN KEY (status) REFERENCES sales_statuses(code),
    CONSTRAINT fk_sales_payment_status_code FOREIGN KEY (payment_status) REFERENCES sales_payment_statuses(code),
    CONSTRAINT chk_sales_amounts CHECK (
        subtotal >= 0 AND discount_amount >= 0 AND taxable_amount >= 0
        AND cgst_amount >= 0 AND sgst_amount >= 0 AND igst_amount >= 0
        AND total_tax_amount >= 0 AND grand_total >= 0
        AND paid_amount >= 0 AND balance_amount >= 0
    )
);

CREATE INDEX idx_sales_sale_date ON sales (sale_date);
CREATE INDEX idx_sales_status ON sales (status);
CREATE INDEX idx_sales_payment_status ON sales (payment_status);
CREATE INDEX idx_sales_customer_id ON sales (customer_id);
CREATE INDEX idx_sales_sale_date_status ON sales (sale_date, status);

-- 4. SALES PRODUCTS
CREATE TABLE sales_products (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    sale_id BIGINT NOT NULL
        REFERENCES sales(id) ON DELETE RESTRICT,
    product_id BIGINT NOT NULL
        REFERENCES products(id) ON DELETE RESTRICT,
    product_code VARCHAR(50) NOT NULL,
    product_name VARCHAR(200) NOT NULL,
    quantity NUMERIC(14, 3) NOT NULL,
    unit VARCHAR(20) NOT NULL,
    unit_price NUMERIC(14, 2) NOT NULL,
    discount_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    taxable_amount NUMERIC(14, 2) NOT NULL,
    hsn_code VARCHAR(20),
    gst_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    cgst_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    sgst_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    igst_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    cgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    igst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_tax_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    line_total NUMERIC(14, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sales_product_quantity CHECK (quantity > 0),
    CONSTRAINT chk_sales_product_amounts CHECK (
        unit_price >= 0 AND discount_amount >= 0 AND taxable_amount >= 0 AND line_total >= 0
    )
);

CREATE INDEX idx_sales_products_sale_id ON sales_products (sale_id);
CREATE INDEX idx_sales_products_product_id ON sales_products (product_id);

-- 5. SALES PAYMENTS
CREATE TABLE sales_payments (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    sale_id BIGINT NOT NULL
        REFERENCES sales(id) ON DELETE RESTRICT,
    payment_method VARCHAR(20) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    reference_number VARCHAR(100),
    payment_date TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sales_payment_method CHECK (payment_method IN ('CASH', 'UPI', 'CARD', 'BANK', 'CREDIT')),
    CONSTRAINT chk_sales_payment_amount CHECK (amount > 0)
);

CREATE INDEX idx_sales_payments_sale_id ON sales_payments (sale_id);
CREATE INDEX idx_sales_payments_payment_date ON sales_payments (payment_date);

-- 6. SALES RETURNS
CREATE TABLE sales_returns (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    sale_id BIGINT NOT NULL
        REFERENCES sales(id) ON DELETE RESTRICT,
    return_date TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reason VARCHAR(500) NOT NULL,
    notes VARCHAR(1000),
    subtotal NUMERIC(14, 2) NOT NULL DEFAULT 0,
    discount_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    taxable_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    igst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_tax_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_return_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'ACCEPTED',
    inspection_status VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED',
    inspection_note VARCHAR(1000),
    inspected_by BIGINT,
    inspected_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sales_return_status CHECK (status IN ('ACCEPTED', 'PARTIALLY_REFUNDED', 'REFUNDED')),
    CONSTRAINT chk_sales_return_amounts CHECK (
        subtotal >= 0 AND discount_amount >= 0 AND taxable_amount >= 0
        AND cgst_amount >= 0 AND sgst_amount >= 0 AND igst_amount >= 0
        AND total_tax_amount >= 0 AND total_return_amount >= 0
    )
);

CREATE INDEX idx_sales_returns_sale_id ON sales_returns (sale_id);
CREATE INDEX idx_sales_returns_date ON sales_returns (return_date);
CREATE INDEX idx_sales_returns_status ON sales_returns (status);

-- 7. SALES RETURN PRODUCTS
CREATE TABLE sales_return_products (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    sales_return_id BIGINT NOT NULL
        REFERENCES sales_returns(id) ON DELETE RESTRICT,
    sales_product_id BIGINT NOT NULL
        REFERENCES sales_products(id) ON DELETE RESTRICT,
    product_id BIGINT NOT NULL
        REFERENCES products(id) ON DELETE RESTRICT,
    product_code VARCHAR(50) NOT NULL,
    product_name VARCHAR(200) NOT NULL,
    quantity NUMERIC(14, 3) NOT NULL,
    unit VARCHAR(20) NOT NULL,
    unit_price NUMERIC(14, 2) NOT NULL,
    discount_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    taxable_amount NUMERIC(14, 2) NOT NULL,
    hsn_code VARCHAR(20),
    gst_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    cgst_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    sgst_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    igst_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    cgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    igst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_tax_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    line_total NUMERIC(14, 2) NOT NULL,
    disposition VARCHAR(20) NOT NULL DEFAULT 'RESTOCK',
    condition_notes VARCHAR(300),
    inspection_notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sales_return_product_quantity CHECK (quantity > 0),
    CONSTRAINT chk_sales_return_product_amounts CHECK (
        unit_price >= 0 AND discount_amount >= 0 AND taxable_amount >= 0 AND line_total >= 0
    ),
    CONSTRAINT chk_sales_return_product_disposition CHECK (disposition IN ('RESTOCK', 'QUARANTINE', 'SCRAP'))
);

CREATE INDEX idx_sales_return_products_return_id ON sales_return_products (sales_return_id);
CREATE INDEX idx_sales_return_products_sales_product_id ON sales_return_products (sales_product_id);
CREATE INDEX idx_sales_return_products_product_id ON sales_return_products (product_id);

-- 8. SALES REFUNDS
CREATE TABLE sales_refunds (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    sales_return_id BIGINT NOT NULL
        REFERENCES sales_returns(id) ON DELETE RESTRICT,
    payment_method VARCHAR(20) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    reference_number VARCHAR(100),
    refund_date TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    notes VARCHAR(500),
    idempotency_key VARCHAR(100) UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sales_refund_amount CHECK (amount > 0),
    CONSTRAINT chk_sales_refund_payment_method CHECK (payment_method IN ('CASH', 'UPI', 'CARD', 'BANK', 'CREDIT'))
);

CREATE INDEX idx_sales_refunds_return_id ON sales_refunds (sales_return_id);
CREATE INDEX idx_sales_refunds_date ON sales_refunds (refund_date);

-- 9. SALES INVOICE CANCELLATIONS
CREATE TABLE sales_invoice_cancellations (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    sale_id BIGINT NOT NULL UNIQUE
        REFERENCES sales(id) ON DELETE RESTRICT,
    invoice_number VARCHAR(50) NOT NULL,
    idempotency_key VARCHAR(100) UNIQUE,
    cancellation_reason VARCHAR(500) NOT NULL,
    cancelled_by BIGINT NOT NULL
        REFERENCES users(id) ON DELETE RESTRICT,
    cancelled_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    original_grand_total NUMERIC(14, 2) NOT NULL,
    original_taxable_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    original_cgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    original_sgst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    original_igst_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    original_total_tax_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    previously_paid_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    previously_returned_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    previously_refunded_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cancelled_invoice_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    refund_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    refund_method VARCHAR(20),
    refund_status VARCHAR(30) NOT NULL DEFAULT 'NOT_REQUIRED',
    refund_reference VARCHAR(100),
    refund_confirmed_at TIMESTAMPTZ,
    refund_confirmed_by BIGINT REFERENCES users(id) ON DELETE RESTRICT,
    receivable_adjustment_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    gst_adjustment_type VARCHAR(40) NOT NULL DEFAULT 'INVOICE_CANCELLATION',
    gst_adjustment_reference VARCHAR(100),
    credit_note_number VARCHAR(50),
    irn VARCHAR(100),
    irn_status VARCHAR(30) NOT NULL DEFAULT 'NOT_APPLICABLE',
    eway_bill_number VARCHAR(50),
    eway_bill_status VARCHAR(30) NOT NULL DEFAULT 'NOT_APPLICABLE',
    notes VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sic_amounts CHECK (
        original_grand_total >= 0 AND previously_paid_amount >= 0
        AND previously_returned_amount >= 0 AND previously_refunded_amount >= 0
        AND cancelled_invoice_amount >= 0 AND refund_amount >= 0
        AND receivable_adjustment_amount >= 0
    ),
    CONSTRAINT chk_sic_refund_method CHECK (
        refund_method IS NULL OR refund_method IN ('CASH', 'UPI', 'CARD', 'BANK')
    ),
    CONSTRAINT chk_sic_refund_status CHECK (
        refund_status IN ('NOT_REQUIRED', 'PENDING', 'PROCESSING', 'SUCCESSFUL', 'FAILED', 'REVERSED')
    ),
    CONSTRAINT chk_sic_gst_adjustment_type CHECK (
        gst_adjustment_type IN ('INVOICE_CANCELLATION', 'CREDIT_NOTE_REQUIRED', 'NO_TAX_ADJUSTMENT', 'PERIOD_LOCKED')
    )
);

CREATE INDEX idx_sic_sale_id ON sales_invoice_cancellations (sale_id);
CREATE INDEX idx_sic_cancelled_at ON sales_invoice_cancellations (cancelled_at DESC);
CREATE INDEX idx_sic_invoice_number ON sales_invoice_cancellations (invoice_number);

-- 10. SALES INVOICE CANCELLATION ITEMS
CREATE TABLE sales_invoice_cancellation_items (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    cancellation_id BIGINT NOT NULL
        REFERENCES sales_invoice_cancellations(id) ON DELETE RESTRICT,
    sales_product_id BIGINT NOT NULL UNIQUE
        REFERENCES sales_products(id) ON DELETE RESTRICT,
    product_id BIGINT NOT NULL
        REFERENCES products(id) ON DELETE RESTRICT,
    product_code VARCHAR(50) NOT NULL,
    product_name VARCHAR(200) NOT NULL,
    original_quantity NUMERIC(14, 3) NOT NULL,
    previously_returned_quantity NUMERIC(14, 3) NOT NULL DEFAULT 0,
    restored_quantity NUMERIC(14, 3) NOT NULL DEFAULT 0,
    unit VARCHAR(20) NOT NULL,
    taxable_reversed NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cgst_reversed NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sgst_reversed NUMERIC(14, 2) NOT NULL DEFAULT 0,
    igst_reversed NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_tax_reversed NUMERIC(14, 2) NOT NULL DEFAULT 0,
    line_total_reversed NUMERIC(14, 2) NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_sici_quantities CHECK (
        original_quantity > 0 AND previously_returned_quantity >= 0
        AND restored_quantity >= 0
        AND previously_returned_quantity + restored_quantity <= original_quantity
    )
);

CREATE INDEX idx_sici_cancellation_id ON sales_invoice_cancellation_items (cancellation_id);
CREATE INDEX idx_sici_product_id ON sales_invoice_cancellation_items (product_id);

-- 11. SALES CANCELLATION REFUNDS
CREATE TABLE sales_cancellation_refunds (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    cancellation_id BIGINT NOT NULL
        REFERENCES sales_invoice_cancellations(id) ON DELETE RESTRICT,
    sale_id BIGINT NOT NULL
        REFERENCES sales(id) ON DELETE RESTRICT,
    original_payment_id BIGINT
        REFERENCES sales_payments(id) ON DELETE RESTRICT,
    payment_method VARCHAR(20) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    reference_number VARCHAR(100),
    refund_date TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    confirmed_at TIMESTAMPTZ,
    confirmed_by BIGINT REFERENCES users(id) ON DELETE RESTRICT,
    notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_scr_payment_method CHECK (payment_method IN ('CASH', 'UPI', 'CARD', 'BANK')),
    CONSTRAINT chk_scr_status CHECK (status IN ('PENDING', 'PROCESSING', 'SUCCESSFUL', 'FAILED', 'REVERSED'))
);

CREATE INDEX idx_scr_cancellation_id ON sales_cancellation_refunds (cancellation_id);
CREATE INDEX idx_scr_sale_id ON sales_cancellation_refunds (sale_id);
CREATE INDEX idx_scr_original_payment_id ON sales_cancellation_refunds (original_payment_id);
