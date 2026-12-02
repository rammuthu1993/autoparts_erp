-- =============================================================================
-- V7: Expense Categories, Expenses & Daily Business Closings
-- =============================================================================

-- 1. EXPENSE CATEGORIES
CREATE TABLE expense_categories (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX uq_expense_categories_name_lower
    ON expense_categories (LOWER(name));

-- 2. EXPENSES
CREATE TABLE expenses (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    category_id BIGINT NOT NULL
        REFERENCES expense_categories(id) ON DELETE RESTRICT,
    expense_date DATE NOT NULL,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(500),
    amount NUMERIC(14, 2) NOT NULL,
    payment_method VARCHAR(20) NOT NULL,
    reference_number VARCHAR(100),
    notes VARCHAR(500),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by BIGINT NOT NULL
        REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    cancelled_at TIMESTAMPTZ,

    CONSTRAINT chk_expenses_amount CHECK (amount > 0),
    CONSTRAINT chk_expenses_payment_method CHECK (payment_method IN ('CASH', 'UPI', 'CARD', 'BANK')),
    CONSTRAINT chk_expenses_status CHECK (status IN ('ACTIVE', 'CANCELLED'))
);

CREATE INDEX idx_expenses_expense_date ON expenses (expense_date DESC);
CREATE INDEX idx_expenses_category_id ON expenses (category_id);
CREATE INDEX idx_expenses_status_date ON expenses (status, expense_date DESC);
CREATE INDEX idx_expenses_created_by ON expenses (created_by);

-- 3. DAILY CLOSINGS
CREATE TABLE daily_closings (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    business_date DATE NOT NULL UNIQUE,
    closed_by BIGINT NOT NULL
        REFERENCES users(id) ON DELETE RESTRICT,
    closed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    notes VARCHAR(1000),

    -- SALES
    sales_count BIGINT NOT NULL DEFAULT 0,
    sales_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_paid_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_balance_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_cash_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_upi_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_card_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_bank_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_credit_total NUMERIC(14, 2) NOT NULL DEFAULT 0,

    -- SALES RETURNS & REFUNDS
    sales_return_count BIGINT NOT NULL DEFAULT 0,
    sales_return_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_refund_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_refund_cash_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_refund_upi_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_refund_card_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_refund_bank_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    sales_refund_credit_total NUMERIC(14, 2) NOT NULL DEFAULT 0,

    -- PURCHASES & PAYMENTS
    purchase_count BIGINT NOT NULL DEFAULT 0,
    purchase_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    purchase_cash_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    purchase_upi_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    purchase_card_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    purchase_bank_total NUMERIC(14, 2) NOT NULL DEFAULT 0,

    -- EXPENSES
    expense_count BIGINT NOT NULL DEFAULT 0,
    expense_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    expense_cash_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    expense_upi_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    expense_card_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    expense_bank_total NUMERIC(14, 2) NOT NULL DEFAULT 0,

    -- CASH REGISTER TOTALS
    register_count BIGINT NOT NULL DEFAULT 0,
    cash_opening_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cash_in_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cash_out_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cash_expected_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cash_actual_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    cash_difference_total NUMERIC(14, 2) NOT NULL DEFAULT 0,

    CONSTRAINT chk_daily_closing_counts CHECK (
        sales_count >= 0
        AND sales_return_count >= 0
        AND purchase_count >= 0
        AND expense_count >= 0
        AND register_count >= 0
    )
);

CREATE INDEX idx_daily_closings_business_date ON daily_closings (business_date DESC);
CREATE INDEX idx_daily_closings_closed_at ON daily_closings (closed_at);

-- 4. DAILY CLOSING CASH REGISTERS
CREATE TABLE daily_closing_cash_registers (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    daily_closing_id BIGINT NOT NULL
        REFERENCES daily_closings(id) ON DELETE RESTRICT,
    cash_register_session_id BIGINT NOT NULL
        REFERENCES cash_register_sessions(id) ON DELETE RESTRICT,
    register_name VARCHAR(100) NOT NULL,
    opening_balance NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_cash_in NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_cash_out NUMERIC(14, 2) NOT NULL DEFAULT 0,
    expected_closing_balance NUMERIC(14, 2) NOT NULL DEFAULT 0,
    actual_closing_balance NUMERIC(14, 2) NOT NULL DEFAULT 0,
    difference_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,

    CONSTRAINT uq_daily_closing_session UNIQUE (daily_closing_id, cash_register_session_id),
    CONSTRAINT uq_daily_closing_session_global UNIQUE (cash_register_session_id)
);

CREATE INDEX idx_daily_closing_registers_closing_id
    ON daily_closing_cash_registers (daily_closing_id);
