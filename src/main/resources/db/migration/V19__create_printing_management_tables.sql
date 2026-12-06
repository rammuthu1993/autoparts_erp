-- =============================================================================
-- V19: Dynamic Printing Management Tables, Permissions & Default Profiles
-- =============================================================================

CREATE TABLE IF NOT EXISTS printer_devices (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    printer_name VARCHAR(120) NOT NULL,
    system_printer_name VARCHAR(200) NOT NULL,
    printer_category VARCHAR(32) NOT NULL CHECK (
        printer_category IN ('THERMAL', 'LASER', 'INKJET', 'BARCODE_LABEL', 'DOT_MATRIX')
    ),
    connection_type VARCHAR(32) NOT NULL CHECK (
        connection_type IN ('OS_INSTALLED', 'USB_DRIVER', 'NETWORK', 'BROWSER_DIALOG')
    ),
    connection_config JSONB NOT NULL DEFAULT '{}'::jsonb,
    protocol VARCHAR(32) NOT NULL DEFAULT 'OS_DRIVER' CHECK (
        protocol IN ('OS_DRIVER', 'ESC_POS', 'ZPL', 'TSPL')
    ),
    workstation_id VARCHAR(120),
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    last_detected_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_printer_devices_name_workstation
    ON printer_devices (LOWER(printer_name), COALESCE(workstation_id, ''));

CREATE INDEX IF NOT EXISTS idx_printer_devices_category_enabled
    ON printer_devices (printer_category, is_enabled);

CREATE TABLE IF NOT EXISTS print_profiles (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    profile_name VARCHAR(120) NOT NULL UNIQUE,
    printer_category VARCHAR(32) NOT NULL CHECK (
        printer_category IN ('THERMAL', 'LASER', 'INKJET', 'BARCODE_LABEL', 'DOT_MATRIX')
    ),
    paper_size VARCHAR(32) NOT NULL CHECK (
        paper_size IN (
            'A4', 'A5', 'LETTER', 'LEGAL',
            'RECEIPT_58MM', 'RECEIPT_80MM',
            'LABEL_50X25MM', 'LABEL_40X30MM', 'LABEL_100X50MM',
            'CONTINUOUS_80COL', 'CUSTOM'
        )
    ),
    paper_width NUMERIC(8,2) NOT NULL CHECK (paper_width > 0),
    paper_height NUMERIC(8,2) NOT NULL CHECK (paper_height > 0),
    orientation VARCHAR(16) NOT NULL DEFAULT 'PORTRAIT' CHECK (orientation IN ('PORTRAIT', 'LANDSCAPE')),
    margin_top NUMERIC(6,2) NOT NULL DEFAULT 5 CHECK (margin_top >= 0),
    margin_bottom NUMERIC(6,2) NOT NULL DEFAULT 5 CHECK (margin_bottom >= 0),
    margin_left NUMERIC(6,2) NOT NULL DEFAULT 5 CHECK (margin_left >= 0),
    margin_right NUMERIC(6,2) NOT NULL DEFAULT 5 CHECK (margin_right >= 0),
    copies INTEGER NOT NULL DEFAULT 1 CHECK (copies BETWEEN 1 AND 20),
    scale NUMERIC(4,2) NOT NULL DEFAULT 1.00 CHECK (scale >= 0.25 AND scale <= 2.00),
    encoding VARCHAR(32) NOT NULL DEFAULT 'UTF-8',
    cut_after_print BOOLEAN NOT NULL DEFAULT FALSE,
    drawer_kick BOOLEAN NOT NULL DEFAULT FALSE,
    barcode_format VARCHAR(32) DEFAULT 'CODE_128',
    label_width NUMERIC(8,2) CHECK (label_width IS NULL OR label_width > 0),
    label_height NUMERIC(8,2) CHECK (label_height IS NULL OR label_height > 0),
    label_gap NUMERIC(6,2) CHECK (label_gap IS NULL OR label_gap >= 0),
    dpi INTEGER CHECK (dpi IS NULL OR dpi BETWEEN 72 AND 2400),
    header_text VARCHAR(500),
    footer_text VARCHAR(500),
    is_system_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_print_profiles_category
    ON print_profiles (printer_category);

CREATE TABLE IF NOT EXISTS document_print_mappings (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    document_type VARCHAR(48) NOT NULL UNIQUE,
    printer_device_id BIGINT REFERENCES printer_devices(id) ON DELETE SET NULL,
    print_profile_id BIGINT NOT NULL REFERENCES print_profiles(id) ON DELETE RESTRICT,
    default_copies INTEGER NOT NULL DEFAULT 1 CHECK (default_copies BETWEEN 1 AND 20),
    auto_print BOOLEAN NOT NULL DEFAULT FALSE,
    require_preview BOOLEAN NOT NULL DEFAULT TRUE,
    allow_manual_override BOOLEAN NOT NULL DEFAULT TRUE,
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_document_print_mappings_printer
    ON document_print_mappings (printer_device_id);

CREATE TABLE IF NOT EXISTS print_templates (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    template_name VARCHAR(120) NOT NULL,
    document_type VARCHAR(48) NOT NULL,
    layout_type VARCHAR(32) NOT NULL CHECK (
        layout_type IN ('THERMAL_RECEIPT', 'A4_DOCUMENT', 'A5_DOCUMENT', 'BARCODE_LABEL', 'DOT_MATRIX')
    ),
    template_config JSONB NOT NULL DEFAULT '{}'::jsonb,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_print_templates_doc_name
    ON print_templates (document_type, LOWER(template_name));

CREATE TABLE IF NOT EXISTS print_jobs (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    document_type VARCHAR(48) NOT NULL,
    document_id VARCHAR(80),
    document_number VARCHAR(100),
    printer_device_id BIGINT REFERENCES printer_devices(id) ON DELETE SET NULL,
    printer_name_snapshot VARCHAR(120),
    print_profile_id BIGINT REFERENCES print_profiles(id) ON DELETE SET NULL,
    profile_name_snapshot VARCHAR(120),
    copies INTEGER NOT NULL DEFAULT 1 CHECK (copies BETWEEN 1 AND 20),
    execution_environment VARCHAR(24) NOT NULL CHECK (execution_environment IN ('BROWSER', 'ELECTRON')),
    status VARCHAR(32) NOT NULL CHECK (
        status IN ('QUEUED', 'PROCESSING', 'SUBMITTED_TO_OS', 'DIALOG_OPENED', 'COMPLETED', 'FAILED', 'CANCELLED')
    ),
    error_message TEXT,
    requested_by VARCHAR(100),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_print_jobs_requested_at
    ON print_jobs (requested_at DESC);

CREATE INDEX IF NOT EXISTS idx_print_jobs_document
    ON print_jobs (document_type, document_number);

-- Seed Permissions
INSERT INTO permissions (code, name, description, module, action)
VALUES
    ('SETTINGS.PRINTING.VIEW', 'View Printing Settings', 'View printer devices, print profiles, document mappings, templates, and print history', 'SETTINGS', 'VIEW'),
    ('SETTINGS.PRINTING.CREATE', 'Create Printing Settings', 'Register printer devices, print profiles, and print templates', 'SETTINGS', 'CREATE'),
    ('SETTINGS.PRINTING.UPDATE', 'Update Printing Settings', 'Modify printer devices, print profiles, document mappings, and templates', 'SETTINGS', 'UPDATE'),
    ('SETTINGS.PRINTING.DELETE', 'Delete Printing Settings', 'Remove printer devices and custom print profiles', 'SETTINGS', 'DELETE'),
    ('SETTINGS.PRINTING.TEST', 'Test Print', 'Dispatch safe test print jobs without creating business transactions', 'SETTINGS', 'TEST'),
    ('PRINTING.EXECUTE', 'Execute Printing', 'Print ERP documents using configured or selected printers', 'PRINTING', 'EXECUTE'),
    ('PRINTING.REPRINT', 'Reprint Documents', 'Reprint historical print jobs without duplicating transactions', 'PRINTING', 'REPRINT')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'SETTINGS.PRINTING.VIEW',
    'SETTINGS.PRINTING.CREATE',
    'SETTINGS.PRINTING.UPDATE',
    'SETTINGS.PRINTING.DELETE',
    'SETTINGS.PRINTING.TEST',
    'PRINTING.EXECUTE',
    'PRINTING.REPRINT'
)
WHERE r.name = 'ADMIN'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'SETTINGS.PRINTING.VIEW',
    'PRINTING.EXECUTE',
    'PRINTING.REPRINT'
)
WHERE r.name = 'MANAGER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'PRINTING.EXECUTE',
    'PRINTING.REPRINT'
)
WHERE r.name = 'CASHIER'
ON CONFLICT DO NOTHING;

-- Seed Default Print Profiles
INSERT INTO print_profiles (
    profile_name, printer_category, paper_size, paper_width, paper_height,
    orientation, margin_top, margin_bottom, margin_left, margin_right,
    copies, scale, encoding, cut_after_print, drawer_kick,
    barcode_format, label_width, label_height, label_gap, dpi,
    header_text, footer_text, is_system_default
)
VALUES
    ('Thermal 80mm Receipt', 'THERMAL', 'RECEIPT_80MM', 80.00, 297.00, 'PORTRAIT', 2.00, 4.00, 2.00, 2.00, 1, 1.00, 'UTF-8', TRUE, FALSE, 'CODE_128', NULL, NULL, NULL, 203, NULL, 'Thank you for your business!', TRUE),
    ('Thermal 58mm Receipt', 'THERMAL', 'RECEIPT_58MM', 58.00, 297.00, 'PORTRAIT', 2.00, 4.00, 2.00, 2.00, 1, 1.00, 'UTF-8', TRUE, FALSE, 'CODE_128', NULL, NULL, NULL, 203, NULL, 'Thank you for your business!', FALSE),
    ('A4 Standard Laser', 'LASER', 'A4', 210.00, 297.00, 'PORTRAIT', 10.00, 10.00, 10.00, 10.00, 1, 1.00, 'UTF-8', FALSE, FALSE, 'CODE_128', NULL, NULL, NULL, 600, NULL, NULL, TRUE),
    ('A5 Compact Document', 'LASER', 'A5', 148.00, 210.00, 'PORTRAIT', 8.00, 8.00, 8.00, 8.00, 1, 1.00, 'UTF-8', FALSE, FALSE, 'CODE_128', NULL, NULL, NULL, 600, NULL, NULL, FALSE),
    ('Barcode Label 50x25mm', 'BARCODE_LABEL', 'LABEL_50X25MM', 50.00, 25.00, 'PORTRAIT', 1.00, 1.00, 2.00, 2.00, 1, 1.00, 'UTF-8', FALSE, FALSE, 'CODE_128', 50.00, 25.00, 2.00, 203, NULL, NULL, TRUE),
    ('Dot-Matrix Continuous 80-Col', 'DOT_MATRIX', 'CONTINUOUS_80COL', 215.90, 279.40, 'PORTRAIT', 6.00, 6.00, 6.00, 6.00, 1, 1.00, 'ASCII', FALSE, FALSE, 'CODE_128', NULL, NULL, NULL, 180, NULL, NULL, TRUE)
ON CONFLICT (profile_name) DO NOTHING;

-- Seed Default Document Print Mappings
INSERT INTO document_print_mappings (document_type, print_profile_id, default_copies, auto_print, require_preview, allow_manual_override, is_enabled)
SELECT v.document_type, p.id, 1, FALSE, TRUE, TRUE, TRUE
FROM (
    VALUES
        ('SALES_INVOICE', 'Thermal 80mm Receipt'),
        ('SALES_RETURN', 'Thermal 80mm Receipt'),
        ('PAYMENT_RECEIPT', 'Thermal 80mm Receipt'),
        ('PURCHASE_INVOICE', 'A4 Standard Laser'),
        ('PURCHASE_ORDER', 'A4 Standard Laser'),
        ('GRN', 'A4 Standard Laser'),
        ('PRODUCT_BARCODE_LABEL', 'Barcode Label 50x25mm'),
        ('PRODUCT_PRICE_LABEL', 'Barcode Label 50x25mm'),
        ('STOCK_REPORT', 'A4 Standard Laser'),
        ('INVENTORY_REPORT', 'A4 Standard Laser'),
        ('DAILY_CLOSING_REPORT', 'A4 Standard Laser'),
        ('CASH_SESSION_REPORT', 'A4 Standard Laser'),
        ('CUSTOMER_STATEMENT', 'A4 Standard Laser'),
        ('SUPPLIER_STATEMENT', 'A4 Standard Laser'),
        ('QUOTATION', 'A4 Standard Laser'),
        ('DELIVERY_NOTE', 'A4 Standard Laser')
) AS v(document_type, profile_name)
JOIN print_profiles p ON p.profile_name = v.profile_name
ON CONFLICT (document_type) DO NOTHING;

-- Seed Default Print Templates
INSERT INTO print_templates (template_name, document_type, layout_type, template_config, is_default, is_enabled)
VALUES
    ('Standard Thermal 80mm Sales Receipt', 'SALES_INVOICE', 'THERMAL_RECEIPT', '{"showLogo":false,"showGstBreakup":true,"showHsnSac":true,"showCustomerDetails":true,"showPaymentDetails":true,"footerText":"Thank you for your business!"}'::jsonb, TRUE, TRUE),
    ('Standard A4 Tax Invoice', 'SALES_INVOICE', 'A4_DOCUMENT', '{"showLogo":true,"showGstBreakup":true,"showHsnSac":true,"showCustomerDetails":true,"showSignature":true}'::jsonb, FALSE, TRUE),
    ('Standard Thermal Sales Return', 'SALES_RETURN', 'THERMAL_RECEIPT', '{"showGstBreakup":true,"showCustomerDetails":true}'::jsonb, TRUE, TRUE),
    ('Standard A4 Purchase Invoice', 'PURCHASE_INVOICE', 'A4_DOCUMENT', '{"showLogo":true,"showGstBreakup":true,"showHsnSac":true,"showSignature":true}'::jsonb, TRUE, TRUE),
    ('Standard A4 Purchase Order', 'PURCHASE_ORDER', 'A4_DOCUMENT', '{"showLogo":true,"showSignature":true}'::jsonb, TRUE, TRUE),
    ('Standard Product Barcode Label', 'PRODUCT_BARCODE_LABEL', 'BARCODE_LABEL', '{"showPrice":true,"showPartNumber":true,"showProductCode":true,"showGst":false}'::jsonb, TRUE, TRUE),
    ('Standard Product Price Label', 'PRODUCT_PRICE_LABEL', 'BARCODE_LABEL', '{"showPrice":true,"showPartNumber":true,"showProductCode":true,"showGst":true}'::jsonb, TRUE, TRUE),
    ('Standard A4 Report', 'STOCK_REPORT', 'A4_DOCUMENT', '{"showLogo":true,"showGeneratedTimestamp":true}'::jsonb, TRUE, TRUE)
ON CONFLICT DO NOTHING;
