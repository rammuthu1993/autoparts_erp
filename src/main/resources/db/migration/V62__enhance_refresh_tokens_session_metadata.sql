ALTER TABLE refresh_tokens
    ADD COLUMN IF NOT EXISTS last_used_at TIMESTAMPTZ NULL,
    ADD COLUMN IF NOT EXISTS user_agent VARCHAR(255) NULL,
    ADD COLUMN IF NOT EXISTS ip_address VARCHAR(64) NULL;

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_family_active
    ON refresh_tokens(token_family)
    WHERE revoked_at IS NULL;
