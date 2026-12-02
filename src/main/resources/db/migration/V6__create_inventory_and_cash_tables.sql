-- =============================================================================
-- V6: Inventory Movements, Adjustments & Cash Register Sessions / Movements
-- =============================================================================

-- 1. INVENTORY MOVEMENTS
CREATE TABLE inventory_movements (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    product_id BIGINT NOT NULL
        REFERENCES products(id) ON DELETE RESTRICT,
    movement_type VARCHAR(30) NOT NULL,
    reference_type VARCHAR(30) NOT NULL,
    reference_id BIGINT NOT NULL,
    quantity_change NUMERIC(12, 3) NOT NULL,
    quantity_before NUMERIC(12, 3) NOT NULL,
    quantity_after NUMERIC(12, 3) NOT NULL,
    notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_inventory_movement_type CHECK (movement_type IN (
        'PURCHASE_RECEIPT',
        'SALE',
        'SALES_RETURN',
        'SALES_CANCELLATION',
        'PURCHASE_RETURN',
        'ADJUSTMENT',
        'RECONCILIATION',
        'OPENING_STOCK'
    )),
    CONSTRAINT chk_inventory_reference_type CHECK (reference_type IN (
        'PURCHASE',
        'SALE',
        'SALES_RETURN',
        'SALE_CANCELLATION',
        'PURCHASE_RETURN',
        'ADJUSTMENT',
        'RECONCILIATION',
        'OPENING_STOCK'
    )),
    CONSTRAINT chk_inventory_quantity_change CHECK (quantity_change <> 0),
    CONSTRAINT chk_inventory_quantity_before CHECK (quantity_before >= 0),
    CONSTRAINT chk_inventory_quantity_after CHECK (quantity_after >= 0),
    CONSTRAINT chk_inventory_quantity_balance CHECK (quantity_after = quantity_before + quantity_change)
);

CREATE INDEX idx_inventory_movements_product
    ON inventory_movements (product_id, created_at DESC);

CREATE INDEX idx_inventory_movements_reference
    ON inventory_movements (reference_type, reference_id);

-- 2. INVENTORY ADJUSTMENTS
CREATE TABLE inventory_adjustments (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    reason VARCHAR(250) NOT NULL,
    notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_inventory_adjustment_reason CHECK (LENGTH(TRIM(reason)) > 0)
);

CREATE INDEX idx_inventory_adjustments_created_at
    ON inventory_adjustments (created_at DESC);

-- 3. CASH REGISTERS
CREATE TABLE cash_registers (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    register_code VARCHAR(30) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(300),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 4. CASH REGISTER SESSIONS
CREATE TABLE cash_register_sessions (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    cash_register_id BIGINT NOT NULL
        REFERENCES cash_registers(id) ON DELETE RESTRICT,
    opened_by BIGINT NOT NULL
        REFERENCES users(id) ON DELETE RESTRICT,
    opened_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    opening_balance NUMERIC(14, 2) NOT NULL,
    opening_notes VARCHAR(500),
    closed_by BIGINT
        REFERENCES users(id) ON DELETE RESTRICT,
    closed_at TIMESTAMPTZ,
    expected_closing_balance NUMERIC(14, 2),
    actual_closing_balance NUMERIC(14, 2),
    difference_amount NUMERIC(15, 2),
    closing_notes VARCHAR(1000),
    discrepancy_reason VARCHAR(500),
    difference_reason VARCHAR(500),
    denomination_count JSONB,
    denomination_500 INTEGER NOT NULL DEFAULT 0,
    denomination_200 INTEGER NOT NULL DEFAULT 0,
    denomination_100 INTEGER NOT NULL DEFAULT 0,
    denomination_50 INTEGER NOT NULL DEFAULT 0,
    denomination_20 INTEGER NOT NULL DEFAULT 0,
    denomination_10 INTEGER NOT NULL DEFAULT 0,
    coins_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    denominations_used BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',

    CONSTRAINT chk_cash_session_opening_balance CHECK (opening_balance >= 0),
    CONSTRAINT chk_cash_session_status CHECK (status IN ('OPEN', 'CLOSED')),
    CONSTRAINT chk_cash_session_denominations CHECK (
        denomination_500 >= 0
        AND denomination_200 >= 0
        AND denomination_100 >= 0
        AND denomination_50 >= 0
        AND denomination_20 >= 0
        AND denomination_10 >= 0
        AND coins_amount >= 0
    ),
    CONSTRAINT chk_cash_session_closing_values CHECK (
        (
            status = 'OPEN'
            AND closed_at IS NULL
            AND closed_by IS NULL
            AND actual_closing_balance IS NULL
            AND difference_amount IS NULL
        )
        OR
        (
            status = 'CLOSED'
            AND closed_at IS NOT NULL
            AND closed_by IS NOT NULL
            AND actual_closing_balance IS NOT NULL
            AND expected_closing_balance IS NOT NULL
            AND difference_amount IS NOT NULL
        )
    )
);

CREATE UNIQUE INDEX uq_cash_register_open_session
    ON cash_register_sessions (cash_register_id)
    WHERE status = 'OPEN';

CREATE INDEX idx_cash_sessions_register ON cash_register_sessions (cash_register_id);
CREATE INDEX idx_cash_sessions_opened_at ON cash_register_sessions (opened_at);

-- 5. CASH REGISTER MOVEMENTS
CREATE TABLE cash_register_movements (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    session_id BIGINT NOT NULL
        REFERENCES cash_register_sessions(id) ON DELETE RESTRICT,
    movement_type VARCHAR(10) NOT NULL,
    source_type VARCHAR(30) NOT NULL,
    source_uuid UUID,
    amount NUMERIC(14, 2) NOT NULL,
    description VARCHAR(500),
    created_by BIGINT NOT NULL
        REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_cash_movement_type CHECK (movement_type IN ('IN', 'OUT')),
    CONSTRAINT chk_cash_movement_source CHECK (source_type IN (
        'MANUAL',
        'SALE_PAYMENT',
        'PURCHASE_PAYMENT',
        'EXPENSE',
        'SALES_REFUND',
        'SALES_CANCELLATION_REFUND',
        'SUPPLIER_REFUND',
        'CUSTOMER_COLLECTION',
        'ADJUSTMENT'
    )),
    CONSTRAINT chk_cash_movement_amount CHECK (amount > 0)
);

CREATE INDEX idx_cash_movements_session ON cash_register_movements (session_id);
CREATE INDEX idx_cash_movements_created_at ON cash_register_movements (created_at);
CREATE INDEX idx_cash_movements_source ON cash_register_movements (source_type, source_uuid);

CREATE UNIQUE INDEX uq_cash_movement_source
    ON cash_register_movements (source_type, source_uuid)
    WHERE source_uuid IS NOT NULL;
