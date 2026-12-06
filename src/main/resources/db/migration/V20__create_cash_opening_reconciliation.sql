-- =============================================================================
-- V20: Next-Day Cash Opening Reconciliation, Tolerance Settings & Permissions
-- =============================================================================

CREATE TABLE IF NOT EXISTS cash_reconciliation_settings (
    id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    opening_variance_tolerance NUMERIC(14,2) NOT NULL DEFAULT 0.00 CHECK (opening_variance_tolerance >= 0),
    require_approval_above_tolerance BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100)
);

INSERT INTO cash_reconciliation_settings (id, opening_variance_tolerance, require_approval_above_tolerance)
VALUES (1, 0.00, TRUE)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS cash_opening_reconciliations (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    cash_register_id BIGINT NOT NULL REFERENCES cash_registers(id),
    fund_type VARCHAR(24) NOT NULL CHECK (fund_type IN ('PETTY_CASH', 'ACCOUNT')),
    business_date DATE NOT NULL,
    previous_session_id BIGINT REFERENCES cash_register_sessions(id),
    opened_session_id BIGINT REFERENCES cash_register_sessions(id),
    expected_opening_balance NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    actual_opening_balance NUMERIC(14,2) NOT NULL DEFAULT 0.00 CHECK (actual_opening_balance >= 0),
    difference_amount NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    variance_type VARCHAR(16) NOT NULL CHECK (variance_type IN ('MATCHED', 'SHORTAGE', 'EXCESS')),
    reason_code VARCHAR(64),
    explanation TEXT,
    approval_status VARCHAR(24) NOT NULL CHECK (
        approval_status IN ('NOT_REQUIRED', 'PENDING_APPROVAL', 'APPROVED', 'REJECTED')
    ),
    tolerance_applied NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    opening_notes VARCHAR(500),
    submitted_by BIGINT NOT NULL REFERENCES users(id),
    submitted_by_username VARCHAR(100) NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by BIGINT REFERENCES users(id),
    reviewed_by_username VARCHAR(100),
    reviewed_at TIMESTAMPTZ,
    rejection_reason VARCHAR(500),
    linked_expense_uuid UUID,
    linked_movement_uuid UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_cash_opening_rec_register_fund_date
    ON cash_opening_reconciliations (cash_register_id, fund_type, business_date DESC);

CREATE INDEX IF NOT EXISTS idx_cash_opening_rec_status
    ON cash_opening_reconciliations (approval_status, submitted_at DESC);

-- Seed Permissions
INSERT INTO permissions (code, name, description, module, action)
VALUES
    ('CASH_REGISTER.APPROVE_VARIANCE', 'Approve Opening Cash Variance', 'Approve or reject opening cash shortage/excess variances above tolerance', 'CASH_REGISTER', 'APPROVE_VARIANCE'),
    ('SETTINGS.CASH_RECONCILIATION.VIEW', 'View Cash Reconciliation Settings', 'View opening cash variance tolerance and approval policy', 'SETTINGS', 'VIEW'),
    ('SETTINGS.CASH_RECONCILIATION.UPDATE', 'Update Cash Reconciliation Settings', 'Update opening cash variance tolerance and approval policy', 'SETTINGS', 'UPDATE')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'CASH_REGISTER.APPROVE_VARIANCE',
    'SETTINGS.CASH_RECONCILIATION.VIEW',
    'SETTINGS.CASH_RECONCILIATION.UPDATE'
)
WHERE r.name = 'ADMIN'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('CASH_REGISTER.APPROVE_VARIANCE')
WHERE r.name = 'MANAGER'
ON CONFLICT DO NOTHING;
