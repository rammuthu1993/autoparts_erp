-- =============================================================================
-- V9: AI Assistant, Agent Runs, Conversation Memory, RAG Knowledge & Telemetry
-- =============================================================================

-- 1. AI CONVERSATIONS
CREATE TABLE ai_conversations (
    id UUID PRIMARY KEY,
    user_subject VARCHAR(255) NOT NULL,
    title VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX idx_ai_conversations_user
    ON ai_conversations (user_subject, updated_at DESC);

-- 2. AI MESSAGES
CREATE TABLE ai_messages (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    conversation_id UUID NOT NULL
        REFERENCES ai_conversations(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL
        CHECK (role IN ('USER', 'ASSISTANT', 'TOOL')),
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_ai_messages_conversation
    ON ai_messages (conversation_id, created_at, id);

-- 3. AI TOOL RUNS
CREATE TABLE ai_tool_runs (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    conversation_id UUID NOT NULL
        REFERENCES ai_conversations(id) ON DELETE CASCADE,
    user_subject VARCHAR(255) NOT NULL,
    tool_name VARCHAR(100) NOT NULL,
    arguments JSONB NOT NULL DEFAULT '{}'::jsonb,
    result JSONB,
    status VARCHAR(20) NOT NULL
        CHECK (status IN ('SUCCESS', 'FAILED', 'CANCELLED')),
    error_message TEXT,
    execution_duration_ms BIGINT NOT NULL DEFAULT 0
        CONSTRAINT ai_tool_runs_execution_duration_nonnegative CHECK (execution_duration_ms >= 0),
    rows_returned INTEGER NOT NULL DEFAULT 0
        CONSTRAINT ai_tool_runs_rows_returned_nonnegative CHECK (rows_returned >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_ai_tool_runs_conversation
    ON ai_tool_runs (conversation_id, created_at);

CREATE INDEX idx_ai_tool_runs_user_created
    ON ai_tool_runs (user_subject, created_at DESC);

-- 4. AI AGENT RUNS
CREATE TABLE ai_agent_runs (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL
        REFERENCES ai_conversations(id),
    user_subject VARCHAR(150) NOT NULL,
    status VARCHAR(30) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 1,
    error_message TEXT,
    started_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,

    CONSTRAINT chk_ai_agent_runs_status
        CHECK (status IN ('RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED')),
    CONSTRAINT chk_ai_agent_runs_attempt_count
        CHECK (attempt_count >= 1)
);

CREATE INDEX idx_ai_agent_runs_conversation ON ai_agent_runs (conversation_id);
CREATE INDEX idx_ai_agent_runs_user ON ai_agent_runs (user_subject);
CREATE INDEX idx_ai_agent_runs_status ON ai_agent_runs (status);

-- 5. AI IDEMPOTENCY KEYS
CREATE TABLE ai_idempotency_keys (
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

CREATE INDEX idx_ai_idempotency_expires_at
    ON ai_idempotency_keys (expires_at);

-- 6. AI CONVERSATION MEMORY
CREATE TABLE ai_conversation_memory (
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

CREATE INDEX idx_ai_conversation_memory_user
    ON ai_conversation_memory (user_subject, updated_at DESC);

CREATE INDEX idx_ai_conversation_memory_expires
    ON ai_conversation_memory (expires_at);

-- 7. AI SECURITY AUDIT EVENTS
CREATE TABLE ai_security_audit_events (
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

CREATE INDEX idx_ai_security_audit_events_created_at
    ON ai_security_audit_events (created_at DESC);
CREATE INDEX idx_ai_security_audit_events_subject
    ON ai_security_audit_events (subject, created_at DESC);
CREATE INDEX idx_ai_security_audit_events_type
    ON ai_security_audit_events (event_type, created_at DESC);

-- 8. AI USAGE METRICS
CREATE TABLE ai_usage_metrics (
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

CREATE INDEX idx_ai_usage_metrics_created_at
    ON ai_usage_metrics (created_at DESC);
CREATE INDEX idx_ai_usage_metrics_provider_model
    ON ai_usage_metrics (provider, model, created_at DESC);
CREATE INDEX idx_ai_usage_metrics_conversation
    ON ai_usage_metrics (conversation_id, created_at DESC);

-- 9. KNOWLEDGE DOCUMENTS & CHUNKS (RAG)
CREATE TABLE knowledge_documents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_code VARCHAR(100) NOT NULL,
    title VARCHAR(255) NOT NULL,
    document_type VARCHAR(50) NOT NULL
        CHECK (document_type IN ('POLICY', 'MANUAL', 'SOP', 'GUIDELINE', 'HANDBOOK', 'SPECIFICATION', 'FAQ')),
    content_format VARCHAR(20) NOT NULL
        CHECK (content_format IN ('MARKDOWN', 'TEXT', 'PDF', 'CSV', 'HTML', 'JSON')),
    version INTEGER NOT NULL DEFAULT 1
        CHECK (version >= 1),
    required_role VARCHAR(50) NOT NULL DEFAULT 'PUBLIC'
        CHECK (required_role IN ('ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_CASHIER', 'PUBLIC')),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    approval_status VARCHAR(50) NOT NULL DEFAULT 'PENDING_APPROVAL',
    approved_by VARCHAR(150),
    approved_at TIMESTAMPTZ,
    rejected_by VARCHAR(150),
    rejected_at TIMESTAMPTZ,
    effective_from TIMESTAMPTZ,
    effective_until TIMESTAMPTZ,
    ingestion_status VARCHAR(30) NOT NULL DEFAULT 'COMPLETED',
    ingestion_error TEXT,
    embedding_model VARCHAR(120),
    embedding_dimensions INTEGER,
    embedding_version INTEGER NOT NULL DEFAULT 1,
    file_name VARCHAR(255) NOT NULL,
    file_hash_sha256 VARCHAR(64) NOT NULL,
    file_size_bytes BIGINT NOT NULL
        CHECK (file_size_bytes > 0),
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_by VARCHAR(150) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_knowledge_doc_code_version UNIQUE (document_code, version),
    CONSTRAINT chk_knowledge_docs_approval_status
        CHECK (approval_status IN ('APPROVED', 'PENDING_APPROVAL', 'REJECTED')),
    CONSTRAINT chk_knowledge_docs_ingestion_status CHECK (ingestion_status IN (
        'UPLOADED', 'VALIDATING', 'EXTRACTING', 'CHUNKING',
        'EMBEDDING', 'INDEXING', 'COMPLETED',
        'VALIDATION_FAILED', 'EXTRACTION_FAILED', 'EMBEDDING_FAILED', 'INDEXING_FAILED'
    ))
);

CREATE UNIQUE INDEX uq_knowledge_documents_single_active_version
    ON knowledge_documents (document_code)
    WHERE active = TRUE;

CREATE INDEX idx_knowledge_docs_lookup
    ON knowledge_documents (document_code, active);

CREATE INDEX idx_knowledge_docs_role
    ON knowledge_documents (required_role, active);

CREATE INDEX idx_knowledge_docs_approval
    ON knowledge_documents (approval_status, active, effective_from, effective_until);

CREATE TABLE knowledge_chunks (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    document_id UUID NOT NULL
        REFERENCES knowledge_documents(id) ON DELETE CASCADE,
    chunk_index INTEGER NOT NULL
        CHECK (chunk_index >= 0),
    section_title VARCHAR(255),
    chunk_text TEXT NOT NULL,
    token_count INTEGER NOT NULL
        CHECK (token_count > 0),
    chunk_hash_sha256 VARCHAR(64) NOT NULL,
    page_number INTEGER,
    embedding DOUBLE PRECISION[],
    embedding_model VARCHAR(120),
    embedding_dimensions INTEGER,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    chunk_vector TSVECTOR GENERATED ALWAYS AS (
        to_tsvector('english', coalesce(section_title, '') || ' ' || chunk_text)
    ) STORED,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_knowledge_chunk_doc_idx UNIQUE (document_id, chunk_index)
);

CREATE INDEX idx_knowledge_chunks_tsv ON knowledge_chunks USING GIN (chunk_vector);
CREATE INDEX idx_knowledge_chunks_active ON knowledge_chunks (active);
CREATE INDEX idx_knowledge_chunks_document ON knowledge_chunks (document_id);
CREATE INDEX idx_knowledge_chunks_embedding_meta
    ON knowledge_chunks (embedding_model, embedding_dimensions)
    WHERE active = TRUE AND embedding IS NOT NULL;
