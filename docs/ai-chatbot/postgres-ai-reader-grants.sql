-- Run as the database owner/administrator after creating the login role.
-- Set the role password out-of-band; never commit it to source control.
-- This grants SELECT only to the tables used by Plan 2 tools and live PBAC checks.

GRANT CONNECT ON DATABASE autoparts_erp TO autoparts_ai_reader;
GRANT USAGE ON SCHEMA public TO autoparts_ai_reader;

GRANT SELECT ON TABLE
    users,
    roles,
    user_roles,
    permissions,
    role_permissions,
    products,
    product_categories,
    product_brands,
    inventory_movements,
    sales,
    sales_products,
    sales_payments,
    purchases,
    purchase_products,
    purchase_payments,
    customers,
    suppliers,
    expenses,
    sales_returns,
    sales_refunds,\n    sales_invoice_cancellations,
    purchase_returns,
    supplier_credits,
    supplier_credit_applications,
    supplier_refunds,
    cash_registers,
    cash_register_sessions,
    daily_closings,
    tax_rates,
    audit_logs,
    knowledge_documents,
    knowledge_chunks
TO autoparts_ai_reader;

-- Explicitly do NOT grant INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES,
-- TRIGGER, CREATE, ownership, or sequence privileges.
