ALTER TABLE personal_debts
    ADD COLUMN IF NOT EXISTS fund_type VARCHAR(20) NOT NULL DEFAULT 'NONE';

ALTER TABLE personal_debts
    DROP CONSTRAINT IF EXISTS chk_personal_debts_fund_type;

ALTER TABLE personal_debts
    ADD CONSTRAINT chk_personal_debts_fund_type
    CHECK (fund_type IN ('NONE', 'PETTY_CASH', 'ACCOUNT'));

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
        'FUND_TRANSFER',
        'PERSONAL_DEBT'
    ));
