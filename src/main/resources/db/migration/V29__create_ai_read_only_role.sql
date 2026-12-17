
-- V29__create_ai_read_only_role.sql
--
-- Creates and configures the restricted AI database role.
-- Executed automatically by Flyway.
--
-- Required Flyway placeholder:
-- ai-reader-password
--
-- Never hardcode the database password in this migration.

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_roles
        WHERE rolname = 'autoparts_ai_reader'
    ) THEN
        CREATE ROLE autoparts_ai_reader;
    END IF;
END
$$;

-- Enforce least-privilege role attributes.
ALTER ROLE autoparts_ai_reader
    LOGIN
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOINHERIT
    NOREPLICATION
    NOBYPASSRLS;

-- Set the password from the Flyway placeholder.
DO $$
BEGIN
    EXECUTE format(
        'ALTER ROLE autoparts_ai_reader PASSWORD %L',
        '${ai-reader-password}'
    );
END
$$;

-- Default all transactions for this role to read-only.
ALTER ROLE autoparts_ai_reader
    SET default_transaction_read_only = on;

-- Database and schema access.
GRANT CONNECT ON DATABASE autoparts_erp
    TO autoparts_ai_reader;

GRANT USAGE ON SCHEMA public
    TO autoparts_ai_reader;

-- Start from zero direct table and sequence privileges.
REVOKE ALL PRIVILEGES
    ON ALL TABLES IN SCHEMA public
    FROM autoparts_ai_reader;

REVOKE ALL PRIVILEGES
    ON ALL SEQUENCES IN SCHEMA public
    FROM autoparts_ai_reader;

REVOKE CREATE ON SCHEMA public
    FROM autoparts_ai_reader;

-- Remove previous direct column-level SELECT grants.
DO $$
DECLARE
    column_record RECORD;
BEGIN
    FOR column_record IN
        SELECT
            n.nspname,
            c.relname,
            a.attname
        FROM pg_catalog.pg_class c
        JOIN pg_catalog.pg_namespace n
            ON n.oid = c.relnamespace
        JOIN pg_catalog.pg_attribute a
            ON a.attrelid = c.oid
        WHERE n.nspname = 'public'
          AND c.relkind IN ('r', 'p')
          AND a.attnum > 0
          AND NOT a.attisdropped
    LOOP
        EXECUTE format(
            'REVOKE SELECT (%I) ON TABLE %I.%I FROM autoparts_ai_reader',
            column_record.attname,
            column_record.nspname,
            column_record.relname
        );
    END LOOP;
END
$$;

-- Explicit AI tool read allowlist.
-- Do not replace this with SELECT ON ALL TABLES.

GRANT SELECT ON TABLE
    public.ai_tool_runs,
    public.audit_logs,
    public.cash_register_movements,
    public.cash_register_sessions,
    public.cash_registers,
    public.customers,
    public.daily_closings,
    public.expense_categories,
    public.expenses,
    public.inventory_adjustments,
    public.inventory_movements,
    public.products,
    public.purchase_products,
    public.purchase_payments,
    public.purchase_return_products,
    public.purchase_returns,
    public.purchases,
    public.sales,
    public.sales_invoice_cancellations,
    public.sales_payments,
    public.sales_products,
    public.sales_refunds,
    public.sales_return_products,
    public.sales_returns,
    public.supplier_credit_applications,
    public.supplier_credits,
    public.supplier_refunds,
    public.suppliers,
    public.knowledge_documents,
    public.knowledge_chunks
TO autoparts_ai_reader;

-- users: allow only id and username.
-- Never grant table-level SELECT on users.
REVOKE ALL PRIVILEGES
    ON TABLE public.users
    FROM autoparts_ai_reader;

REVOKE SELECT (id, username)
    ON TABLE public.users
    FROM autoparts_ai_reader;

GRANT SELECT (id, username)
    ON TABLE public.users
    TO autoparts_ai_reader;

-- Do not grant privileges on future tables automatically.
-- Every new AI-tool table must be reviewed and explicitly added.
