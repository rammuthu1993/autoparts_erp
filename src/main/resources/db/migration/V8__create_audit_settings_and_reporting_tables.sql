-- =============================================================================
-- V8: Audit Logs, Report Resolutions & Targets, Admin Settings, API Idempotency
-- =============================================================================

-- 1. AUDIT LOGS
CREATE TABLE audit_logs (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    user_id BIGINT NULL
        REFERENCES users(id) ON DELETE SET NULL,
    username VARCHAR(100) NOT NULL,
    action VARCHAR(50) NOT NULL,
    entity_type VARCHAR(100) NOT NULL,
    entity_id VARCHAR(100),
    description VARCHAR(500),
    old_values JSONB,
    new_values JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_audit_logs_action CHECK (
        action IN ('CREATE', 'UPDATE', 'DELETE', 'CANCEL', 'APPROVE', 'REFUND', 'ADJUST')
    )
);

CREATE INDEX idx_audit_logs_user_id ON audit_logs (user_id);
CREATE INDEX idx_audit_logs_entity ON audit_logs (entity_type, entity_id);
CREATE INDEX idx_audit_logs_action ON audit_logs (action);
CREATE INDEX idx_audit_logs_created_at ON audit_logs (created_at DESC);
CREATE INDEX idx_audit_logs_username_lower ON audit_logs (LOWER(username));
CREATE INDEX idx_audit_logs_entity_id ON audit_logs (entity_id);

-- 2. REPORT ISSUE RESOLUTIONS & TARGETS
CREATE TABLE report_issue_resolutions (
    issue_key VARCHAR(200) PRIMARY KEY,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    notes VARCHAR(1000),
    updated_by BIGINT NOT NULL
        REFERENCES users(id) ON DELETE RESTRICT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_report_issue_resolution_status
        CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED'))
);

CREATE INDEX idx_report_issue_resolutions_status
    ON report_issue_resolutions (status, updated_at DESC);

CREATE TABLE report_targets (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE,
    metric_key VARCHAR(30) NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    product_id BIGINT REFERENCES products(id) ON DELETE RESTRICT,
    category_id BIGINT REFERENCES product_categories(id) ON DELETE RESTRICT,
    target_value NUMERIC(14, 2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by BIGINT NOT NULL
        REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_report_target_metric CHECK (metric_key IN (
        'MONTHLY_SALES',
        'PRODUCT_SALES',
        'CATEGORY_REVENUE',
        'EXPENSE_BUDGET'
    )),
    CONSTRAINT chk_report_target_period CHECK (period_start <= period_end),
    CONSTRAINT chk_report_target_value CHECK (target_value >= 0),
    CONSTRAINT chk_report_target_dimension CHECK (
        (metric_key IN ('MONTHLY_SALES', 'EXPENSE_BUDGET')
            AND product_id IS NULL AND category_id IS NULL)
        OR (metric_key = 'PRODUCT_SALES'
            AND product_id IS NOT NULL AND category_id IS NULL)
        OR (metric_key = 'CATEGORY_REVENUE'
            AND category_id IS NOT NULL AND product_id IS NULL)
    )
);

CREATE UNIQUE INDEX uq_report_target_scope
    ON report_targets (
        metric_key,
        period_start,
        period_end,
        COALESCE(product_id, 0),
        COALESCE(category_id, 0)
    )
    WHERE active = TRUE;

CREATE INDEX idx_report_targets_period
    ON report_targets (period_start, period_end)
    WHERE active = TRUE;

-- 3. BUSINESS PROFILE SETTINGS
CREATE TABLE business_profile_settings (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    business_name VARCHAR(200) NOT NULL,
    legal_name VARCHAR(200),
    gstin VARCHAR(15),
    pan VARCHAR(10),
    registered_address VARCHAR(500),
    shop_address VARCHAR(500),
    city VARCHAR(100),
    state VARCHAR(100),
    state_code VARCHAR(10),
    pincode VARCHAR(10),
    phone VARCHAR(20),
    email VARCHAR(150),
    logo_url VARCHAR(500),
    currency VARCHAR(10) NOT NULL DEFAULT 'INR',
    time_zone VARCHAR(60) NOT NULL DEFAULT 'Asia/Kolkata',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 4. INVOICE & DOCUMENT SETTINGS
CREATE TABLE invoice_document_settings (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    invoice_prefix VARCHAR(20) NOT NULL DEFAULT 'INV',
    number_padding INTEGER NOT NULL DEFAULT 6 CHECK (number_padding BETWEEN 4 AND 10),
    fy_reset_policy VARCHAR(30) NOT NULL DEFAULT 'ANNUAL_FY' CHECK (fy_reset_policy IN ('NONE', 'ANNUAL_FY')),
    print_page_size VARCHAR(30) NOT NULL DEFAULT 'A4' CHECK (print_page_size IN ('A4', 'A5', 'THERMAL_80MM')),
    copy_count INTEGER NOT NULL DEFAULT 1 CHECK (copy_count BETWEEN 1 AND 5),
    show_gst_breakdown BOOLEAN NOT NULL DEFAULT TRUE,
    show_hsn_sac BOOLEAN NOT NULL DEFAULT TRUE,
    terms_and_conditions VARCHAR(1000),
    footer_text VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 5. FINANCIAL YEAR SETTINGS
CREATE TABLE financial_year_settings (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    fy_label VARCHAR(30) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    period_lock_date DATE,
    prevent_locked_period_edits BOOLEAN NOT NULL DEFAULT TRUE,
    last_reopen_reason VARCHAR(500),
    is_current BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_financial_year_dates CHECK (start_date < end_date)
);

-- 6. AUDIT RETENTION SETTINGS
CREATE TABLE audit_retention_settings (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    retention_days INTEGER NOT NULL DEFAULT 365 CHECK (retention_days >= 30 AND retention_days <= 3650),
    archive_frequency VARCHAR(20) NOT NULL DEFAULT 'MONTHLY' CHECK (archive_frequency IN ('DAILY', 'WEEKLY', 'MONTHLY')),
    archive_destination VARCHAR(255) NOT NULL DEFAULT 'server-managed-archive',
    last_archive_at TIMESTAMPTZ,
    last_archive_status VARCHAR(30) NOT NULL DEFAULT 'NOT_RUN',
    last_archive_error VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 7. API IDEMPOTENCY KEYS
CREATE TABLE api_idempotency_keys (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    operation_scope VARCHAR(120) NOT NULL,
    idempotency_key VARCHAR(150) NOT NULL,
    request_hash VARCHAR(128) NOT NULL,
    resource_uuid UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_api_idempotency_scope_key UNIQUE (operation_scope, idempotency_key)
);
