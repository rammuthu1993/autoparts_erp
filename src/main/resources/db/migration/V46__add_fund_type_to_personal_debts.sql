ALTER TABLE personal_debts
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20) NOT NULL DEFAULT 'NONE';

ALTER TABLE personal_debts
    DROP CONSTRAINT IF EXISTS chk_personal_debts_fund_type;

ALTER TABLE personal_debts
    ADD CONSTRAINT chk_personal_debts_fund_type
    CHECK (fund_type IN ('NONE', 'PETTY_CASH', 'ACCOUNT'));
