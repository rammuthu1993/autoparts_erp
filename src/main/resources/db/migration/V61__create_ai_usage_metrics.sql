CREATE TABLE IF NOT EXISTS ai_usage_metrics (
    id BIGSERIAL PRIMARY KEY,
    usage_id UUID NOT NULL DEFAULT gen_random_uuid(),
    provider VARCHAR(80) NOT NULL,
    model VARCHAR(120) NOT NULL,
    operation_category VARCHAR(60) NOT NULL,
    conversation_id UUID NULL,
    subject VARCHAR(200) NOT NULL,
    input_tokens INT NOT NULL DEFAULT 0,
    output_tokens INT NOT NULL DEFAULT 0,
    total_tokens INT NOT NULL DEFAULT 0,
    embedding_tokens INT NOT NULL DEFAULT 0,
    estimated_usage BOOLEAN NOT NULL DEFAULT TRUE,
    estimated_cost NUMERIC(14, 6) NOT NULL DEFAULT 0,
    currency VARCHAR(12) NOT NULL DEFAULT 'USD',
    pricing_version VARCHAR(40) NOT NULL DEFAULT 'unconfigured',
    duration_ms BIGINT NOT NULL DEFAULT 0,
    outcome VARCHAR(40) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_usage_metrics_created_at
    ON ai_usage_metrics (created_at DESC);

CREATE INDEX IF NOT EXISTS idx_ai_usage_metrics_provider_model
    ON ai_usage_metrics (provider, model, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_ai_usage_metrics_conversation
    ON ai_usage_metrics (conversation_id, created_at DESC);
