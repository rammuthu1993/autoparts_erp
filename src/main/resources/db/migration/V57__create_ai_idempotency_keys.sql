-- Phase 1: Request idempotency tracking for AI chat submissions.
-- Forward-only migration.

CREATE TABLE IF NOT EXISTS ai_idempotency_keys (
    id UUID PRIMARY KEY,
    user_subject VARCHAR(255) NOT NULL,
    conversation_scope VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL
        CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'FAILED', 'CANCELLED')),
    conversation_id UUID
        REFERENCES ai_conversations(id) ON DELETE CASCADE,
    response_content TEXT,
    user_message_saved BOOLEAN NOT NULL DEFAULT FALSE,
    error_code VARCHAR(64),
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_ai_idempotency_scope
        UNIQUE (user_subject, conversation_scope, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_ai_idempotency_expires_at
    ON ai_idempotency_keys(expires_at);
