-- =============================================================================
-- V3: Customer & Supplier Party Masters
-- =============================================================================

-- 1. CUSTOMERS
CREATE SEQUENCE customer_code_seq
    START WITH 1
    INCREMENT BY 1;

CREATE TABLE customers (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    customer_code VARCHAR(50) NOT NULL UNIQUE,
    customer_name VARCHAR(200) NOT NULL,
    customer_type VARCHAR(30) NOT NULL DEFAULT 'RETAIL',
    contact_person VARCHAR(150),
    phone VARCHAR(20),
    alternate_phone VARCHAR(20),
    email VARCHAR(150),
    address VARCHAR(500),
    shipping_address VARCHAR(500),
    city VARCHAR(100),
    state VARCHAR(100),
    pincode VARCHAR(10),
    gstin VARCHAR(15),
    gst_registration_type VARCHAR(30),
    credit_limit NUMERIC(12, 2),
    credit_period_days INTEGER,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_customers_credit_limit
        CHECK (credit_limit IS NULL OR credit_limit >= 0),
    CONSTRAINT chk_customers_credit_period
        CHECK (credit_period_days IS NULL OR credit_period_days >= 0)
);

CREATE INDEX idx_customers_name ON customers (LOWER(customer_name));
CREATE INDEX idx_customers_phone ON customers (phone);
CREATE INDEX idx_customers_active ON customers (active);
CREATE INDEX idx_customers_type ON customers (customer_type);

CREATE INDEX idx_customers_email_lower
    ON customers (LOWER(TRIM(email)))
    WHERE email IS NOT NULL AND TRIM(email) <> '';

CREATE INDEX idx_customers_gstin_upper
    ON customers (UPPER(TRIM(gstin)))
    WHERE gstin IS NOT NULL AND TRIM(gstin) <> '';

CREATE INDEX idx_customers_city_lower
    ON customers (LOWER(city))
    WHERE city IS NOT NULL;

CREATE INDEX idx_customers_state_lower
    ON customers (LOWER(state))
    WHERE state IS NOT NULL;

-- 2. SUPPLIERS
CREATE SEQUENCE supplier_code_seq
    START WITH 1
    INCREMENT BY 1;

CREATE TABLE suppliers (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    supplier_code VARCHAR(50),
    supplier_name VARCHAR(200) NOT NULL,
    supplier_type VARCHAR(30) NOT NULL DEFAULT 'DISTRIBUTOR',
    contact_person VARCHAR(150),
    phone VARCHAR(20) NOT NULL,
    alternate_phone VARCHAR(20),
    email VARCHAR(254),
    address VARCHAR(500),
    city VARCHAR(100),
    state VARCHAR(100),
    pincode VARCHAR(10),
    gstin VARCHAR(15),
    gst_registration_type VARCHAR(30),
    payment_terms_days INTEGER NOT NULL DEFAULT 0,
    credit_limit NUMERIC(12, 2),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_suppliers_payment_terms
        CHECK (payment_terms_days >= 0),
    CONSTRAINT chk_suppliers_credit_limit
        CHECK (credit_limit IS NULL OR credit_limit >= 0)
);

CREATE INDEX idx_suppliers_name ON suppliers (LOWER(supplier_name));
CREATE INDEX idx_suppliers_active ON suppliers (active);
CREATE INDEX idx_suppliers_type ON suppliers (supplier_type);

CREATE UNIQUE INDEX uq_suppliers_code
    ON suppliers (supplier_code)
    WHERE supplier_code IS NOT NULL;

CREATE UNIQUE INDEX uq_suppliers_name_lower
    ON suppliers (LOWER(TRIM(supplier_name)));

CREATE UNIQUE INDEX uq_suppliers_phone_normalized
    ON suppliers (REGEXP_REPLACE(TRIM(phone), '[[:space:]]+', '', 'g'));

CREATE UNIQUE INDEX uq_suppliers_email_lower
    ON suppliers (LOWER(TRIM(email)))
    WHERE email IS NOT NULL AND TRIM(email) <> '';

CREATE UNIQUE INDEX uq_suppliers_gstin
    ON suppliers (UPPER(TRIM(gstin)))
    WHERE gstin IS NOT NULL AND TRIM(gstin) <> '';

CREATE INDEX idx_suppliers_email_lower
    ON suppliers (LOWER(TRIM(email)))
    WHERE email IS NOT NULL AND TRIM(email) <> '';

CREATE INDEX idx_suppliers_city_lower
    ON suppliers (LOWER(city))
    WHERE city IS NOT NULL;

CREATE INDEX idx_suppliers_state_lower
    ON suppliers (LOWER(state))
    WHERE state IS NOT NULL;
