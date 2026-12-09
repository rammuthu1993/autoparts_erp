-- Cash Register Denomination Counting, Reconciliation Enhancements, and Configurable Cash Movement Categories

-- 1. Configurable Cash Movement Categories
CREATE TABLE IF NOT EXISTS cash_movement_categories (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    direction VARCHAR(10) NOT NULL CHECK (direction IN ('IN', 'OUT')),
    description VARCHAR(500),
    accounting_classification VARCHAR(60) NOT NULL DEFAULT 'BUSINESS_OPERATING',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_cash_movement_categories_name_dir
    ON cash_movement_categories (LOWER(name), direction);

-- Seed default IN categories
INSERT INTO cash_movement_categories (name, direction, description, accounting_classification, active)
VALUES
    ('Owner Capital Introduced', 'IN', 'Capital introduced by owner into the business', 'CAPITAL_INTRODUCED', TRUE),
    ('Additional Business Capital', 'IN', 'Additional capital injected into business funds', 'CAPITAL_INTRODUCED', TRUE),
    ('Loan Received', 'IN', 'Loan amount received into business funds', 'LOAN_RECEIPT', TRUE),
    ('Miscellaneous Business Receipt', 'IN', 'Other miscellaneous business cash receipt', 'MISCELLANEOUS_RECEIPT', TRUE),
    ('Cash Transfer In', 'IN', 'Internal cash transfer received from another business fund', 'INTERNAL_TRANSFER', TRUE)
ON CONFLICT DO NOTHING;

-- Seed default OUT categories
INSERT INTO cash_movement_categories (name, direction, description, accounting_classification, active)
VALUES
    ('Owner Withdrawal', 'OUT', 'Personal withdrawal by business owner', 'OWNER_WITHDRAWAL', TRUE),
    ('Personal Expense', 'OUT', 'Non-business personal expense paid from cash', 'NON_BUSINESS', TRUE),
    ('Bank Deposit', 'OUT', 'Cash deposited into business bank account', 'BANK_DEPOSIT', TRUE),
    ('Loan Repayment', 'OUT', 'Repayment of business loan principal', 'LOAN_REPAYMENT', TRUE),
    ('Non-business Withdrawal', 'OUT', 'Non-business cash withdrawal', 'NON_BUSINESS', TRUE),
    ('Miscellaneous Business Payment', 'OUT', 'Other miscellaneous business payment', 'MISCELLANEOUS_PAYMENT', TRUE),
    ('Cash Transfer Out', 'OUT', 'Internal cash transfer sent to another business fund', 'INTERNAL_TRANSFER', TRUE)
ON CONFLICT DO NOTHING;

-- 2. Enhance cash_register_movements
ALTER TABLE cash_register_movements
    ADD COLUMN IF NOT EXISTS category_id BIGINT REFERENCES cash_movement_categories(id),
    ADD COLUMN IF NOT EXISTS accounting_classification VARCHAR(60),
    ADD COLUMN IF NOT EXISTS reference_number VARCHAR(100),
    ADD COLUMN IF NOT EXISTS transaction_date DATE,
    ADD COLUMN IF NOT EXISTS approved_by BIGINT REFERENCES users(id),
    ADD COLUMN IF NOT EXISTS approved_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS reversed_by BIGINT REFERENCES users(id),
    ADD COLUMN IF NOT EXISTS reversed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS reversal_of_id BIGINT REFERENCES cash_register_movements(id);

-- 3. Supported Cash Denominations
CREATE TABLE IF NOT EXISTS cash_denominations (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    denomination_value NUMERIC(10, 2) NOT NULL UNIQUE CHECK (denomination_value > 0),
    label VARCHAR(30) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 0
);

INSERT INTO cash_denominations (denomination_value, label, active, sort_order)
VALUES
    (10.00, '₹10', TRUE, 1),
    (20.00, '₹20', TRUE, 2),
    (50.00, '₹50', TRUE, 3),
    (100.00, '₹100', TRUE, 4),
    (200.00, '₹200', TRUE, 5),
    (500.00, '₹500', TRUE, 6)
ON CONFLICT (denomination_value) DO NOTHING;

-- 4. Denomination-wise counts per reconciliation
CREATE TABLE IF NOT EXISTS cash_reconciliation_denominations (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reconciliation_id BIGINT NOT NULL REFERENCES cash_opening_reconciliations(id) ON DELETE CASCADE,
    denomination_value NUMERIC(10, 2) NOT NULL,
    note_count INT NOT NULL DEFAULT 0 CHECK (note_count >= 0),
    subtotal NUMERIC(14, 2) NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_cash_recon_denom_recon_id
    ON cash_reconciliation_denominations (reconciliation_id);

-- 5. Enhance cash_opening_reconciliations
ALTER TABLE cash_opening_reconciliations
    ADD COLUMN IF NOT EXISTS opening_cash_balance NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS total_cash_received NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS total_cash_paid_out NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS reconciliation_type VARCHAR(30) NOT NULL DEFAULT 'OPENING',
    ADD COLUMN IF NOT EXISTS adjustment_movement_id BIGINT REFERENCES cash_register_movements(id);
