CREATE TABLE IF NOT EXISTS personal_debts (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    reference_number VARCHAR(40) NOT NULL UNIQUE,
    person_name VARCHAR(150) NOT NULL,
    phone VARCHAR(30),
    amount NUMERIC(12, 2) NOT NULL,
    given_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(20) NOT NULL DEFAULT 'NOT_RECEIVED',
    received_at TIMESTAMPTZ,
    notes VARCHAR(500),
    created_by VARCHAR(150),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_personal_debts_amount CHECK (amount > 0),
    CONSTRAINT chk_personal_debts_status CHECK (status IN ('NOT_RECEIVED', 'RECEIVED'))
);

CREATE INDEX IF NOT EXISTS idx_personal_debts_status_given
    ON personal_debts (status, given_at DESC, id DESC);
