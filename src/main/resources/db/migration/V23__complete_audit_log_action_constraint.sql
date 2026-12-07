-- Expand audit action constraint for all actions emitted by current ERP services.
-- Preserve historical actions and include issued-sale cancellation, inventory
-- reconciliation, and inventory return audit events.
ALTER TABLE public.audit_logs
    DROP CONSTRAINT IF EXISTS chk_audit_logs_action;

ALTER TABLE public.audit_logs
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
            'TRANSFER',
            'SCRAP_RETURN',
            'QUARANTINE_RETURN'
        )
    );
