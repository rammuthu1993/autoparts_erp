-- Phase 2: Persistent conversation working memory and incremental summaries.
-- Forward-only migration.

CREATE TABLE IF NOT EXISTS ai_conversation_memory (
    conversation_id UUID PRIMARY KEY
        REFERENCES ai_conversations(id) ON DELETE CASCADE,
    user_subject VARCHAR(255) NOT NULL,
    memory_state JSONB NOT NULL DEFAULT '{}'::jsonb,
    summary_text TEXT NOT NULL DEFAULT '',
    summary_version INTEGER NOT NULL DEFAULT 0
        CHECK (summary_version >= 0),
    summarized_message_count INTEGER NOT NULL DEFAULT 0
        CHECK (summarized_message_count >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_ai_conversation_memory_user
    ON ai_conversation_memory(user_subject, updated_at DESC);

CREATE INDEX IF NOT EXISTS idx_ai_conversation_memory_expires
    ON ai_conversation_memory(expires_at);
