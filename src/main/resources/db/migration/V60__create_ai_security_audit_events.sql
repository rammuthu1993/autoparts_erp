CREATE TABLE IF NOT EXISTS ai_security_audit_events (
    id BIGSERIAL PRIMARY KEY,
    event_id UUID NOT NULL DEFAULT gen_random_uuid(),
    event_type VARCHAR(80) NOT NULL,
    severity VARCHAR(20) NOT NULL,
    outcome VARCHAR(40) NOT NULL,
    subject VARCHAR(200) NOT NULL,
    conversation_id UUID NULL,
    correlation_id VARCHAR(120) NULL,
    resource_type VARCHAR(80) NULL,
    resource_id VARCHAR(160) NULL,
    summary VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_security_audit_events_created_at
    ON ai_security_audit_events (created_at DESC);

CREATE INDEX IF NOT EXISTS idx_ai_security_audit_events_subject
    ON ai_security_audit_events (subject, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_ai_security_audit_events_type
    ON ai_security_audit_events (event_type, created_at DESC);
