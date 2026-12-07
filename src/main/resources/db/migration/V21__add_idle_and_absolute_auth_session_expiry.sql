-- Bind each refresh-token family to one login session with fixed absolute expiry.
ALTER TABLE refresh_tokens
    ADD COLUMN last_activity_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN absolute_expires_at TIMESTAMPTZ;

-- Existing JWTs do not carry a session identifier. Revoke legacy active refresh-token
-- families so every user performs one fresh login and receives a session-bound JWT.
UPDATE refresh_tokens
SET revoked_at = COALESCE(revoked_at, CURRENT_TIMESTAMP)
WHERE revoked_at IS NULL;

-- Preserve the original login-time cap for historical token families.
UPDATE refresh_tokens rt
SET absolute_expires_at = family.first_created_at + INTERVAL '6 days'
FROM (
    SELECT token_family, MIN(created_at) AS first_created_at
    FROM refresh_tokens
    GROUP BY token_family
) family
WHERE rt.token_family = family.token_family
  AND rt.absolute_expires_at IS NULL;

ALTER TABLE refresh_tokens
    ALTER COLUMN absolute_expires_at SET NOT NULL;

CREATE INDEX idx_refresh_tokens_family_session_expiry
    ON refresh_tokens (token_family, absolute_expires_at, last_activity_at)
    WHERE revoked_at IS NULL;
