-- =============================================================================
-- V13: Dual Fund Management (PETTY_CASH and ACCOUNT)
-- =============================================================================

-- 1. CASH REGISTER SESSIONS: Add fund_type and per-fund open session uniqueness
ALTER TABLE cash_register_sessions
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20) NOT NULL DEFAULT 'PETTY_CASH';

ALTER TABLE cash_register_sessions
    DROP CONSTRAINT IF EXISTS chk_cash_session_fund_type;

ALTER TABLE cash_register_sessions
    ADD CONSTRAINT chk_cash_session_fund_type CHECK (fund_type IN ('PETTY_CASH', 'ACCOUNT'));

DROP INDEX IF EXISTS uq_cash_register_open_session;

CREATE UNIQUE INDEX uq_cash_register_open_session_fund
    ON cash_register_sessions (cash_register_id, fund_type)
    WHERE status = 'OPEN';

CREATE INDEX IF NOT EXISTS idx_cash_sessions_fund_type
    ON cash_register_sessions (fund_type, opened_at DESC);

-- 2. CASH REGISTER MOVEMENTS: Add fund_type, transfer_reference, reference_number & FUND_TRANSFER source
ALTER TABLE cash_register_movements
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20) NOT NULL DEFAULT 'PETTY_CASH',
    ADD COLUMN IF NOT EXISTS transfer_reference UUID,
    ADD COLUMN IF NOT EXISTS reference_number VARCHAR(100);

ALTER TABLE cash_register_movements
    DROP CONSTRAINT IF EXISTS chk_cash_movement_fund_type;

ALTER TABLE cash_register_movements
    ADD CONSTRAINT chk_cash_movement_fund_type CHECK (fund_type IN ('PETTY_CASH', 'ACCOUNT'));

ALTER TABLE cash_register_movements
    DROP CONSTRAINT IF EXISTS chk_cash_movement_source;

ALTER TABLE cash_register_movements
    ADD CONSTRAINT chk_cash_movement_source CHECK (source_type IN (
        'MANUAL',
        'SALE_PAYMENT',
        'PURCHASE_PAYMENT',
        'EXPENSE',
        'SALES_REFUND',
        'SALES_CANCELLATION_REFUND',
        'SUPPLIER_REFUND',
        'CUSTOMER_COLLECTION',
        'ADJUSTMENT',
        'FUND_TRANSFER'
    ));

DROP INDEX IF EXISTS uq_cash_movement_source;

CREATE UNIQUE INDEX uq_cash_movement_source
    ON cash_register_movements (source_type, source_uuid, movement_type)
    WHERE source_uuid IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_cash_movements_fund_type
    ON cash_register_movements (fund_type, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_cash_movements_transfer_ref
    ON cash_register_movements (transfer_reference)
    WHERE transfer_reference IS NOT NULL;

-- 3. TRANSACTION TABLES: Add fund_type column with safe, non-assuming historical backfill
ALTER TABLE sales_payments
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20);
ALTER TABLE sales_payments
    DROP CONSTRAINT IF EXISTS chk_sales_payments_fund_type;
ALTER TABLE sales_payments
    ADD CONSTRAINT chk_sales_payments_fund_type CHECK (fund_type IS NULL OR fund_type IN ('PETTY_CASH', 'ACCOUNT'));

ALTER TABLE sales_refunds
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20);
ALTER TABLE sales_refunds
    DROP CONSTRAINT IF EXISTS chk_sales_refunds_fund_type;
ALTER TABLE sales_refunds
    ADD CONSTRAINT chk_sales_refunds_fund_type CHECK (fund_type IS NULL OR fund_type IN ('PETTY_CASH', 'ACCOUNT'));

ALTER TABLE sales_cancellation_refunds
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20);
ALTER TABLE sales_cancellation_refunds
    DROP CONSTRAINT IF EXISTS chk_scr_fund_type;
ALTER TABLE sales_cancellation_refunds
    ADD CONSTRAINT chk_scr_fund_type CHECK (fund_type IS NULL OR fund_type IN ('PETTY_CASH', 'ACCOUNT'));

ALTER TABLE purchase_payments
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20);
ALTER TABLE purchase_payments
    DROP CONSTRAINT IF EXISTS chk_purchase_payments_fund_type;
ALTER TABLE purchase_payments
    ADD CONSTRAINT chk_purchase_payments_fund_type CHECK (fund_type IS NULL OR fund_type IN ('PETTY_CASH', 'ACCOUNT'));

ALTER TABLE supplier_refunds
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20);
ALTER TABLE supplier_refunds
    DROP CONSTRAINT IF EXISTS chk_supplier_refunds_fund_type;
ALTER TABLE supplier_refunds
    ADD CONSTRAINT chk_supplier_refunds_fund_type CHECK (fund_type IS NULL OR fund_type IN ('PETTY_CASH', 'ACCOUNT'));

ALTER TABLE expenses
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20);
ALTER TABLE expenses
    DROP CONSTRAINT IF EXISTS chk_expenses_fund_type;
ALTER TABLE expenses
    ADD CONSTRAINT chk_expenses_fund_type CHECK (fund_type IS NULL OR fund_type IN ('PETTY_CASH', 'ACCOUNT'));

CREATE INDEX IF NOT EXISTS idx_sales_payments_fund_type ON sales_payments (fund_type);
CREATE INDEX IF NOT EXISTS idx_purchase_payments_fund_type ON purchase_payments (fund_type);
CREATE INDEX IF NOT EXISTS idx_expenses_fund_type ON expenses (fund_type);

-- Safe historical backfill:
-- Digital/bank channels -> ACCOUNT; CASH with a recorded cash movement -> PETTY_CASH;
-- Historical CASH without a verifiable movement or CREDIT stays NULL (undetermined).
UPDATE sales_payments sp
SET fund_type = 'ACCOUNT'
WHERE sp.fund_type IS NULL AND sp.payment_method IN ('UPI', 'CARD', 'BANK');

UPDATE sales_payments sp
SET fund_type = 'PETTY_CASH'
WHERE sp.fund_type IS NULL
  AND sp.payment_method = 'CASH'
  AND EXISTS (
      SELECT 1 FROM cash_register_movements m
      WHERE m.source_type = 'SALE_PAYMENT' AND m.source_uuid = sp.uuid
  );

UPDATE sales_refunds sr
SET fund_type = 'ACCOUNT'
WHERE sr.fund_type IS NULL AND sr.payment_method IN ('UPI', 'CARD', 'BANK');

UPDATE sales_refunds sr
SET fund_type = 'PETTY_CASH'
WHERE sr.fund_type IS NULL
  AND sr.payment_method = 'CASH'
  AND EXISTS (
      SELECT 1 FROM cash_register_movements m
      WHERE m.source_type = 'SALES_REFUND' AND m.source_uuid = sr.uuid
  );

UPDATE sales_cancellation_refunds scr
SET fund_type = 'ACCOUNT'
WHERE scr.fund_type IS NULL AND scr.payment_method IN ('UPI', 'CARD', 'BANK');

UPDATE sales_cancellation_refunds scr
SET fund_type = 'PETTY_CASH'
WHERE scr.fund_type IS NULL
  AND scr.payment_method = 'CASH'
  AND EXISTS (
      SELECT 1 FROM cash_register_movements m
      WHERE m.source_type = 'SALES_CANCELLATION_REFUND' AND m.source_uuid = scr.uuid
  );

UPDATE purchase_payments pp
SET fund_type = 'ACCOUNT'
WHERE pp.fund_type IS NULL AND pp.payment_method IN ('UPI', 'CARD', 'BANK');

UPDATE purchase_payments pp
SET fund_type = 'PETTY_CASH'
WHERE pp.fund_type IS NULL
  AND pp.payment_method = 'CASH'
  AND EXISTS (
      SELECT 1 FROM cash_register_movements m
      WHERE m.source_type = 'PURCHASE_PAYMENT' AND m.source_uuid = pp.uuid
  );

UPDATE supplier_refunds sr
SET fund_type = 'ACCOUNT'
WHERE sr.fund_type IS NULL AND sr.payment_method IN ('UPI', 'CARD', 'BANK');

UPDATE supplier_refunds sr
SET fund_type = 'PETTY_CASH'
WHERE sr.fund_type IS NULL
  AND sr.payment_method = 'CASH'
  AND EXISTS (
      SELECT 1 FROM cash_register_movements m
      WHERE m.source_type = 'SUPPLIER_REFUND' AND m.source_uuid = sr.uuid
  );

UPDATE expenses e
SET fund_type = 'ACCOUNT'
WHERE e.fund_type IS NULL AND e.payment_method IN ('UPI', 'CARD', 'BANK');

UPDATE expenses e
SET fund_type = 'PETTY_CASH'
WHERE e.fund_type IS NULL
  AND e.payment_method = 'CASH'
  AND EXISTS (
      SELECT 1 FROM cash_register_movements m
      WHERE m.source_type = 'EXPENSE' AND m.source_uuid = e.uuid
  );

-- 4. DAILY CLOSINGS: Independent Petty Cash and Account reconciliation columns
ALTER TABLE daily_closing_cash_registers
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20) NOT NULL DEFAULT 'PETTY_CASH';

ALTER TABLE daily_closing_cash_registers
    DROP CONSTRAINT IF EXISTS chk_dccr_fund_type;

ALTER TABLE daily_closing_cash_registers
    ADD CONSTRAINT chk_dccr_fund_type CHECK (fund_type IN ('PETTY_CASH', 'ACCOUNT'));

ALTER TABLE daily_closings
    ADD COLUMN IF NOT EXISTS petty_cash_opening_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS petty_cash_in_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS petty_cash_out_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS petty_cash_expected_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS petty_cash_actual_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS petty_cash_difference_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS account_opening_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS account_in_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS account_out_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS account_expected_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS account_actual_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS account_difference_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS fund_transfer_total NUMERIC(14, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS account_verified_by BIGINT REFERENCES users(id) ON DELETE RESTRICT,
    ADD COLUMN IF NOT EXISTS account_verified_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS account_reconciliation_notes VARCHAR(1000);

-- Backfill existing historical daily_closings petty_cash_* from existing cash_* totals
UPDATE daily_closings
SET petty_cash_opening_total = cash_opening_total,
    petty_cash_in_total = cash_in_total,
    petty_cash_out_total = cash_out_total,
    petty_cash_expected_total = cash_expected_total,
    petty_cash_actual_total = cash_actual_total,
    petty_cash_difference_total = cash_difference_total
WHERE petty_cash_opening_total = 0
  AND petty_cash_in_total = 0
  AND petty_cash_out_total = 0
  AND (cash_opening_total <> 0 OR cash_in_total <> 0 OR cash_out_total <> 0 OR cash_actual_total <> 0);
