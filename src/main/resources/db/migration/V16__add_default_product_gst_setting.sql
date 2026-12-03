CREATE TABLE IF NOT EXISTS tax_default_settings (
    id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    default_tax_rate_uuid UUID REFERENCES tax_rates(uuid),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO tax_default_settings (id, default_tax_rate_uuid)
SELECT 1, (
    SELECT uuid FROM tax_rates
    WHERE gst_rate = 0.00 AND active = TRUE
    ORDER BY effective_from DESC, id ASC
    LIMIT 1
)
ON CONFLICT (id) DO NOTHING;
