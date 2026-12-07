-- Allow every audit action currently emitted by application services.
-- Keep the constraint explicit so unsupported or misspelled actions are rejected.
ALTER TABLE audit_logs
    DROP CONSTRAINT IF EXISTS chk_audit_logs_action;

ALTER TABLE audit_logs
    ADD CONSTRAINT chk_audit_logs_action
    CHECK (
        action IN (
            'CREATE',
            'UPDATE',
            'DELETE',
            'CANCEL',
            'APPROVE',
            'REFUND',
            'ADJUST',
            'CANCEL_ISSUED',
            'RECONCILE',
            'TRANSFER'
        )
    );
