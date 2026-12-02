-- =============================================================================
-- V11: Seed Master, Reference, RBAC/PBAC & Default Configuration Data
-- =============================================================================

-- 1. ROLES
INSERT INTO roles (uuid, name, description)
VALUES
    ('11111111-1111-4111-8111-111111111111', 'ADMIN', 'Full ERP administration access'),
    ('22222222-2222-4222-8222-222222222222', 'MANAGER', 'ERP management access'),
    ('33333333-3333-4333-8333-333333333333', 'CASHIER', 'Sales and billing access')
ON CONFLICT (name) DO NOTHING;

-- 2. PERMISSIONS CATALOGUE
INSERT INTO permissions (code, name, description, module, action)
VALUES
    -- Dashboard
    ('DASHBOARD.VIEW', 'View Dashboard', 'Access main operational dashboard statistics and metrics', 'DASHBOARD', 'VIEW'),

    -- Products
    ('PRODUCTS.VIEW', 'View Products', 'Search and inspect product catalog, stock status, and barcodes', 'PRODUCTS', 'VIEW'),
    ('PRODUCTS.CREATE', 'Create Products', 'Register new products in catalog', 'PRODUCTS', 'CREATE'),
    ('PRODUCTS.UPDATE', 'Update Products', 'Edit product details, pricing, and reorder levels', 'PRODUCTS', 'UPDATE'),
    ('PRODUCTS.DEACTIVATE', 'Deactivate Products', 'Deactivate or archive products', 'PRODUCTS', 'DEACTIVATE'),

    -- Categories
    ('CATEGORIES.VIEW', 'View Categories', 'View product categories', 'CATEGORIES', 'VIEW'),
    ('CATEGORIES.CREATE', 'Create Categories', 'Create product categories', 'CATEGORIES', 'CREATE'),
    ('CATEGORIES.UPDATE', 'Update Categories', 'Edit product categories', 'CATEGORIES', 'UPDATE'),
    ('CATEGORIES.DEACTIVATE', 'Deactivate Categories', 'Deactivate product categories', 'CATEGORIES', 'DEACTIVATE'),

    -- Brands
    ('BRANDS.VIEW', 'View Brands', 'View product brands', 'BRANDS', 'VIEW'),
    ('BRANDS.CREATE', 'Create Brands', 'Create product brands', 'BRANDS', 'CREATE'),
    ('BRANDS.UPDATE', 'Update Brands', 'Edit product brands', 'BRANDS', 'UPDATE'),
    ('BRANDS.DEACTIVATE', 'Deactivate Brands', 'Deactivate product brands', 'BRANDS', 'DEACTIVATE'),

    -- Customers
    ('CUSTOMERS.VIEW', 'View Customers', 'View and search customer profiles', 'CUSTOMERS', 'VIEW'),
    ('CUSTOMERS.CREATE', 'Create Customers', 'Register new customer accounts', 'CUSTOMERS', 'CREATE'),
    ('CUSTOMERS.UPDATE', 'Update Customers', 'Edit customer profiles and contact details', 'CUSTOMERS', 'UPDATE'),
    ('CUSTOMERS.DEACTIVATE', 'Deactivate Customers', 'Deactivate customer accounts', 'CUSTOMERS', 'DEACTIVATE'),
    ('CUSTOMERS.LEDGER_VIEW', 'View Customer Ledger', 'Inspect customer financial ledgers and statements', 'CUSTOMERS', 'LEDGER_VIEW'),

    -- Suppliers
    ('SUPPLIERS.VIEW', 'View Suppliers', 'View and search suppliers', 'SUPPLIERS', 'VIEW'),
    ('SUPPLIERS.CREATE', 'Create Suppliers', 'Register new suppliers', 'SUPPLIERS', 'CREATE'),
    ('SUPPLIERS.UPDATE', 'Update Suppliers', 'Edit supplier details and contacts', 'SUPPLIERS', 'UPDATE'),
    ('SUPPLIERS.DEACTIVATE', 'Deactivate Suppliers', 'Deactivate suppliers', 'SUPPLIERS', 'DEACTIVATE'),
    ('SUPPLIERS.LEDGER_VIEW', 'View Supplier Ledger', 'Inspect supplier financial ledgers and balances', 'SUPPLIERS', 'LEDGER_VIEW'),

    -- Purchases
    ('PURCHASES.VIEW', 'View Purchases', 'View purchase orders and order details', 'PURCHASES', 'VIEW'),
    ('PURCHASES.CREATE', 'Create Purchases', 'Create purchase orders', 'PURCHASES', 'CREATE'),
    ('PURCHASES.UPDATE', 'Update Draft Purchases', 'Edit draft purchase orders before receiving', 'PURCHASES', 'UPDATE'),
    ('PURCHASES.CANCEL', 'Cancel Draft Purchases', 'Cancel draft purchase orders before receiving', 'PURCHASES', 'CANCEL'),
    ('PURCHASES.RECEIVE', 'Receive Purchases', 'Receive purchased goods into inventory', 'PURCHASES', 'RECEIVE'),
    ('PURCHASES.PAYMENT_RECORD', 'Record Purchase Payments', 'Record payments made to suppliers', 'PURCHASES', 'PAYMENT_RECORD'),
    ('PURCHASES.PAYMENT_VIEW', 'View Purchase Payments', 'Inspect purchase payment details', 'PURCHASES', 'PAYMENT_VIEW'),
    ('PURCHASES.LEDGER_VIEW', 'View Purchase Ledger', 'Inspect purchase accounting ledgers', 'PURCHASES', 'LEDGER_VIEW'),

    -- Purchase Returns
    ('PURCHASE_RETURNS.VIEW', 'View Purchase Returns', 'View purchase return records', 'PURCHASE_RETURNS', 'VIEW'),
    ('PURCHASE_RETURNS.CREATE', 'Create Purchase Returns', 'Return purchased items to supplier and debit credit notes', 'PURCHASE_RETURNS', 'CREATE'),

    -- Sales
    ('SALES.VIEW', 'View Sales', 'View sales orders and invoice history', 'SALES', 'VIEW'),
    ('SALES.CREATE', 'Create Sales', 'Initiate sales orders and add line items', 'SALES', 'CREATE'),
    ('SALES.COMPLETE', 'Complete Sales', 'Finalize billing, accept payments, and issue invoices', 'SALES', 'COMPLETE'),
    ('SALES.CANCEL', 'Cancel Sales', 'Void and cancel draft sales invoices', 'SALES', 'CANCEL'),
    ('SALES.CANCEL_ISSUED', 'Cancel Issued Sales Invoices', 'Cancel already issued sales invoices with stock, receivable, refund, and GST reversal', 'SALES', 'CANCEL_ISSUED'),
    ('SALES.PAYMENT_RECORD', 'Record Sales Payments', 'Record payments against sales invoices', 'SALES', 'PAYMENT_RECORD'),
    ('SALES.LEDGER_VIEW', 'View Sales Ledger', 'Inspect sales transaction ledgers', 'SALES', 'LEDGER_VIEW'),

    -- Sales Returns
    ('SALES_RETURNS.VIEW', 'View Sales Returns', 'View customer sales returns', 'SALES_RETURNS', 'VIEW'),
    ('SALES_RETURNS.CREATE', 'Create Sales Returns', 'Initiate customer return and restock items', 'SALES_RETURNS', 'CREATE'),
    ('SALES_RETURNS.INSPECT', 'Inspect Sales Returns', 'Inspect returned items and assign restock/quarantine/scrap disposition', 'SALES_RETURNS', 'INSPECT'),
    ('SALES_RETURNS.REFUND', 'Process Sales Refunds', 'Issue cash or credit refunds to customers', 'SALES_RETURNS', 'REFUND'),

    -- Inventory
    ('INVENTORY.VIEW', 'View Inventory', 'Inspect inventory stock levels, valuations, and movements', 'INVENTORY', 'VIEW'),
    ('INVENTORY.ADJUST', 'Adjust Inventory', 'Perform manual stock adjustments', 'INVENTORY', 'ADJUST'),
    ('INVENTORY.RECONCILE', 'Reconcile Inventory', 'Perform physical stock count reconciliation', 'INVENTORY', 'RECONCILE'),

    -- Cash Registers
    ('CASH_REGISTER.VIEW', 'View Cash Registers', 'View cash register status and movements', 'CASH_REGISTER', 'VIEW'),
    ('CASH_REGISTER.CREATE', 'Create Cash Register', 'Create physical cash register terminals', 'CASH_REGISTER', 'CREATE'),
    ('CASH_REGISTER.OPEN', 'Open Cash Register', 'Open a new register shift session', 'CASH_REGISTER', 'OPEN'),
    ('CASH_REGISTER.CLOSE', 'Close Cash Register', 'Close register session and record end-of-shift counts', 'CASH_REGISTER', 'CLOSE'),

    -- Daily Closing
    ('DAILY_CLOSING.VIEW', 'View Daily Closings', 'View daily business closing summaries and history', 'DAILY_CLOSING', 'VIEW'),
    ('DAILY_CLOSING.PERFORM', 'Perform Daily Closing', 'Execute end-of-day reconciliation and closing', 'DAILY_CLOSING', 'PERFORM'),

    -- Expenses
    ('EXPENSES.VIEW', 'View Expenses', 'View operational expenses', 'EXPENSES', 'VIEW'),
    ('EXPENSES.CREATE', 'Create Expenses', 'Record new business expenses', 'EXPENSES', 'CREATE'),
    ('EXPENSES.UPDATE', 'Update Expenses', 'Edit expense vouchers', 'EXPENSES', 'UPDATE'),
    ('EXPENSES.CANCEL', 'Cancel Expenses', 'Cancel or void expense records', 'EXPENSES', 'CANCEL'),
    ('EXPENSES.LEDGER_VIEW', 'View Expense Ledger', 'Inspect expense ledger accounts', 'EXPENSES', 'LEDGER_VIEW'),

    -- Expense Categories
    ('EXPENSE_CATEGORIES.VIEW', 'View Expense Categories', 'View expense categories', 'EXPENSE_CATEGORIES', 'VIEW'),
    ('EXPENSE_CATEGORIES.CREATE', 'Create Expense Categories', 'Create expense categories', 'EXPENSE_CATEGORIES', 'CREATE'),
    ('EXPENSE_CATEGORIES.UPDATE', 'Update Expense Categories', 'Edit expense categories', 'EXPENSE_CATEGORIES', 'UPDATE'),
    ('EXPENSE_CATEGORIES.DEACTIVATE', 'Deactivate Expense Categories', 'Deactivate expense categories', 'EXPENSE_CATEGORIES', 'DEACTIVATE'),

    -- Reports
    ('REPORTS.VIEW', 'View Operational Reports', 'View sales summaries, daily reports, and inventory valuation', 'REPORTS', 'VIEW'),
    ('REPORTS.ADVANCED_VIEW', 'View Advanced Reports', 'Access reconciliation, data quality, and scenario reports', 'REPORTS', 'ADVANCED_VIEW'),
    ('REPORTS.EXPORT', 'Export Reports', 'Export reports to CSV/PDF files', 'REPORTS', 'EXPORT'),

    -- Tax Rates & Product Tax Mappings
    ('TAX_RATES.VIEW', 'View Tax Rates', 'View GST rates and product tax mappings', 'TAX_RATES', 'VIEW'),
    ('TAX_RATES.CREATE', 'Create Tax Rates', 'Create new GST tax rates', 'TAX_RATES', 'CREATE'),
    ('TAX_RATES.UPDATE', 'Update Tax Rates', 'Edit tax rates and product tax mappings', 'TAX_RATES', 'UPDATE'),
    ('PRODUCT_TAX_MAPPINGS.MANAGE', 'Manage Product Tax Mappings', 'Assign, close, supersede, and bulk-assign product GST mappings', 'TAX_RATES', 'MAPPING_MANAGE'),

    -- User Administration
    ('USERS.VIEW', 'View Users', 'View user accounts, statuses, and profiles', 'USERS', 'VIEW'),
    ('USERS.CREATE', 'Create Users', 'Create new ERP user accounts', 'USERS', 'CREATE'),
    ('USERS.UPDATE', 'Update Users', 'Edit user profile and email', 'USERS', 'UPDATE'),
    ('USERS.STATUS_UPDATE', 'Update User Status', 'Enable or disable user accounts', 'USERS', 'STATUS_UPDATE'),
    ('USERS.ROLES_ASSIGN', 'Assign User Roles', 'Assign and update user roles', 'USERS', 'ROLES_ASSIGN'),
    ('USERS.RESET_PASSWORD', 'Reset User Password', 'Reset passwords for users according to role hierarchy', 'USERS', 'RESET_PASSWORD'),

    -- Role & Permission Administration
    ('ROLES.VIEW', 'View Roles', 'View system roles and descriptions', 'ROLES', 'VIEW'),
    ('ROLES.PERMISSIONS_ASSIGN', 'Assign Role Permissions', 'Assign and modify permissions for roles', 'ROLES', 'PERMISSIONS_ASSIGN'),
    ('PERMISSIONS.VIEW', 'View Permissions', 'View master permission catalogue', 'PERMISSIONS', 'VIEW'),

    -- Audit Logs
    ('AUDIT_LOGS.VIEW', 'View Audit Logs', 'Inspect immutable audit trail', 'AUDIT_LOGS', 'VIEW'),

    -- Settings (ADMIN only)
    ('SETTINGS.BUSINESS_PROFILE.VIEW', 'View Business Profile Settings', 'Read business profile settings', 'SETTINGS', 'VIEW'),
    ('SETTINGS.BUSINESS_PROFILE.UPDATE', 'Update Business Profile Settings', 'Update business profile settings', 'SETTINGS', 'UPDATE'),
    ('SETTINGS.INVOICE.VIEW', 'View Invoice Settings', 'Read invoice and document settings', 'SETTINGS', 'VIEW'),
    ('SETTINGS.INVOICE.UPDATE', 'Update Invoice Settings', 'Update invoice and document settings', 'SETTINGS', 'UPDATE'),
    ('SETTINGS.FINANCIAL_YEAR.VIEW', 'View Financial Year Settings', 'Read financial year settings', 'SETTINGS', 'VIEW'),
    ('SETTINGS.FINANCIAL_YEAR.UPDATE', 'Update Financial Year Settings', 'Update financial year settings', 'SETTINGS', 'UPDATE'),
    ('SETTINGS.AUDIT_RETENTION.VIEW', 'View Audit Retention Settings', 'Read audit retention settings', 'SETTINGS', 'VIEW'),
    ('SETTINGS.AUDIT_RETENTION.UPDATE', 'Update Audit Retention Settings', 'Update audit retention settings', 'SETTINGS', 'UPDATE'),
    ('SETTINGS.SECURITY_POLICY.VIEW', 'View Security Policy', 'Read non-secret server security policy', 'SETTINGS', 'VIEW'),
    ('SETTINGS.RUNTIME.VIEW', 'View Runtime Status', 'Read non-secret runtime health status', 'SETTINGS', 'VIEW'),

    -- AI Assistant
    ('AI_ASSISTANT.USE', 'Use AI Assistant', 'Prompt the AI assistant and manage chat sessions', 'AI_ASSISTANT', 'USE'),
    ('AI_ASSISTANT.DOCUMENT_MANAGE', 'Manage Knowledge Documents', 'Approve and reject AI knowledge documents', 'AI_ASSISTANT', 'DOCUMENT_MANAGE'),
    ('AI_ASSISTANT.EVALUATION_RUN', 'Run AI Evaluations', 'Execute live grounded answer evaluation benchmarks', 'AI_ASSISTANT', 'EVALUATION_RUN')
ON CONFLICT (code) DO NOTHING;

-- 3. ROLE PERMISSIONS
-- 3a. ADMIN: all permissions
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.name = 'ADMIN'
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- 3b. MANAGER: operational management permissions (aligned PBAC matrix)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.name = 'MANAGER'
  AND p.code IN (
      'DASHBOARD.VIEW',
      'PRODUCTS.VIEW', 'PRODUCTS.CREATE', 'PRODUCTS.UPDATE', 'PRODUCTS.DEACTIVATE',
      'CATEGORIES.VIEW', 'CATEGORIES.CREATE', 'CATEGORIES.UPDATE', 'CATEGORIES.DEACTIVATE',
      'BRANDS.VIEW', 'BRANDS.CREATE', 'BRANDS.UPDATE', 'BRANDS.DEACTIVATE',
      'CUSTOMERS.VIEW', 'CUSTOMERS.CREATE', 'CUSTOMERS.UPDATE', 'CUSTOMERS.DEACTIVATE', 'CUSTOMERS.LEDGER_VIEW',
      'SUPPLIERS.VIEW', 'SUPPLIERS.CREATE', 'SUPPLIERS.UPDATE', 'SUPPLIERS.DEACTIVATE', 'SUPPLIERS.LEDGER_VIEW',
      'PURCHASES.VIEW', 'PURCHASES.CREATE', 'PURCHASES.UPDATE', 'PURCHASES.CANCEL', 'PURCHASES.RECEIVE', 'PURCHASES.PAYMENT_RECORD', 'PURCHASES.PAYMENT_VIEW', 'PURCHASES.LEDGER_VIEW',
      'PURCHASE_RETURNS.VIEW', 'PURCHASE_RETURNS.CREATE',
      'SALES.VIEW', 'SALES.CREATE', 'SALES.COMPLETE', 'SALES.CANCEL', 'SALES.CANCEL_ISSUED', 'SALES.PAYMENT_RECORD', 'SALES.LEDGER_VIEW',
      'SALES_RETURNS.VIEW', 'SALES_RETURNS.CREATE', 'SALES_RETURNS.INSPECT',
      'INVENTORY.VIEW', 'INVENTORY.ADJUST', 'INVENTORY.RECONCILE',
      'CASH_REGISTER.VIEW', 'CASH_REGISTER.CREATE', 'CASH_REGISTER.OPEN', 'CASH_REGISTER.CLOSE',
      'DAILY_CLOSING.VIEW', 'DAILY_CLOSING.PERFORM',
      'EXPENSES.VIEW', 'EXPENSES.CREATE', 'EXPENSES.UPDATE', 'EXPENSES.CANCEL', 'EXPENSES.LEDGER_VIEW',
      'EXPENSE_CATEGORIES.VIEW', 'EXPENSE_CATEGORIES.CREATE', 'EXPENSE_CATEGORIES.UPDATE', 'EXPENSE_CATEGORIES.DEACTIVATE',
      'REPORTS.VIEW',
      'TAX_RATES.VIEW', 'PRODUCT_TAX_MAPPINGS.MANAGE',
      'USERS.RESET_PASSWORD',
      'AI_ASSISTANT.USE'
  )
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- 3c. CASHIER: billing & counter operations
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.name = 'CASHIER'
  AND p.code IN (
      'DASHBOARD.VIEW',
      'PRODUCTS.VIEW',
      'CATEGORIES.VIEW',
      'BRANDS.VIEW',
      'CUSTOMERS.VIEW', 'CUSTOMERS.CREATE',
      'SALES.VIEW', 'SALES.CREATE', 'SALES.COMPLETE', 'SALES.PAYMENT_RECORD',
      'SALES_RETURNS.VIEW', 'SALES_RETURNS.CREATE',
      'INVENTORY.VIEW',
      'CASH_REGISTER.VIEW', 'CASH_REGISTER.OPEN', 'CASH_REGISTER.CLOSE',
      'TAX_RATES.VIEW'
  )
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- 4. UNITS OF MEASURE
INSERT INTO units (unit_code, unit_name, symbol, decimal_allowed)
VALUES
    ('PCS', 'Pieces', 'pcs', FALSE),
    ('SET', 'Set', 'set', FALSE),
    ('BOX', 'Box', 'box', FALSE),
    ('PAIR', 'Pair', 'pair', FALSE),
    ('KG', 'Kilogram', 'kg', TRUE),
    ('G', 'Gram', 'g', TRUE),
    ('L', 'Litre', 'L', TRUE),
    ('ML', 'Millilitre', 'ml', TRUE),
    ('M', 'Metre', 'm', TRUE)
ON CONFLICT (unit_code) DO NOTHING;

-- 5. STANDARD INDIAN GST TAX SLABS
INSERT INTO tax_rates (uuid, tax_name, gst_rate, cgst_rate, sgst_rate, igst_rate, effective_from, active, change_reason)
VALUES
    ('a1000000-0000-4000-8000-000000000001', 'GST 0%',  0.00,  0.00,  0.00,  0.00, CURRENT_DATE, TRUE, 'Standard zero-rated GST slab'),
    ('a1000000-0000-4000-8000-000000000002', 'GST 5%',  5.00,  2.50,  2.50,  5.00, CURRENT_DATE, TRUE, 'Standard 5% GST slab'),
    ('a1000000-0000-4000-8000-000000000003', 'GST 12%', 12.00, 6.00,  6.00, 12.00, CURRENT_DATE, TRUE, 'Standard 12% GST slab'),
    ('a1000000-0000-4000-8000-000000000004', 'GST 18%', 18.00, 9.00,  9.00, 18.00, CURRENT_DATE, TRUE, 'Standard 18% GST slab for automotive spare parts'),
    ('a1000000-0000-4000-8000-000000000005', 'GST 28%', 28.00, 14.00, 14.00, 28.00, CURRENT_DATE, TRUE, 'Standard 28% GST slab for applicable automotive components')
ON CONFLICT (tax_name, effective_from) DO NOTHING;

-- 6. SALES STATUS MASTERS
INSERT INTO sales_statuses (code, label, sort_order, active)
VALUES
    ('DRAFT', 'Draft', 10, TRUE),
    ('COMPLETED', 'Issued', 20, TRUE),
    ('CANCELLED', 'Cancelled', 30, TRUE),
    ('PENDING', 'Pending', 40, FALSE)
ON CONFLICT (code) DO UPDATE SET
    label = EXCLUDED.label,
    sort_order = EXCLUDED.sort_order,
    active = EXCLUDED.active,
    updated_at = CURRENT_TIMESTAMP;

INSERT INTO sales_payment_statuses (code, label, sort_order, active)
VALUES
    ('UNPAID', 'Unpaid', 10, TRUE),
    ('PARTIALLY_PAID', 'Partially Paid', 20, TRUE),
    ('PAID', 'Paid', 30, TRUE)
ON CONFLICT (code) DO UPDATE SET
    label = EXCLUDED.label,
    sort_order = EXCLUDED.sort_order,
    active = EXCLUDED.active,
    updated_at = CURRENT_TIMESTAMP;

-- 7. DEFAULT EXPENSE CATEGORIES
INSERT INTO expense_categories (uuid, name, description, active)
VALUES
    ('b1000000-0000-4000-8000-000000000001', 'Shop Rent', 'Monthly retail shop and warehouse lease rent', TRUE),
    ('b1000000-0000-4000-8000-000000000002', 'Electricity & Utilities', 'Power, water, internet, and telecom charges', TRUE),
    ('b1000000-0000-4000-8000-000000000003', 'Freight & Courier', 'Inbound/outbound parcel, transport, and delivery charges', TRUE),
    ('b1000000-0000-4000-8000-000000000004', 'Staff Welfare', 'Tea, snacks, and staff operational allowances', TRUE),
    ('b1000000-0000-4000-8000-000000000005', 'Maintenance & Repairs', 'Shop fixtures, billing hardware, and facility upkeep', TRUE),
    ('b1000000-0000-4000-8000-000000000006', 'Office & Packing Supplies', 'Thermal rolls, stationery, labels, and packing materials', TRUE)
ON CONFLICT DO NOTHING;

-- 8. DEFAULT CASH REGISTER TERMINAL
INSERT INTO cash_registers (uuid, register_code, name, description, active)
VALUES
    ('c1000000-0000-4000-8000-000000000001', 'REG-01', 'Main Billing Counter', 'Primary retail POS cash drawer', TRUE)
ON CONFLICT (register_code) DO NOTHING;

-- 9. DEFAULT BUSINESS & SYSTEM SETTINGS
INSERT INTO business_profile_settings (business_name, legal_name, currency, time_zone)
SELECT 'Guhan Auto Spares', 'Guhan Auto Spares', 'INR', 'Asia/Kolkata'
WHERE NOT EXISTS (SELECT 1 FROM business_profile_settings);

INSERT INTO invoice_document_settings (
    invoice_prefix, number_padding, fy_reset_policy, print_page_size,
    copy_count, show_gst_breakdown, show_hsn_sac, footer_text
)
SELECT 'INV', 6, 'ANNUAL_FY', 'A4', 1, TRUE, TRUE, 'Thank you for your business!'
WHERE NOT EXISTS (SELECT 1 FROM invoice_document_settings);

INSERT INTO financial_year_settings (fy_label, start_date, end_date, prevent_locked_period_edits, is_current)
SELECT 'FY 2026-27', DATE '2026-04-01', DATE '2027-03-31', TRUE, TRUE
WHERE NOT EXISTS (SELECT 1 FROM financial_year_settings);

INSERT INTO audit_retention_settings (retention_days, archive_frequency, archive_destination, last_archive_status)
SELECT 365, 'MONTHLY', 'server-managed-archive', 'NOT_RUN'
WHERE NOT EXISTS (SELECT 1 FROM audit_retention_settings);
