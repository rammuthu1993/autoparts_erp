
-- V31__verify_ai_role_tool.sql
--
-- Verifies the autoparts_ai_reader role using PostgreSQL privilege
-- catalogues and privilege functions.
--
-- IMPORTANT:
-- Flyway runs this migration as its configured migration account.
-- Therefore, do not check current_user = 'autoparts_ai_reader'.
--
-- This migration verifies the privileges of autoparts_ai_reader
-- without requiring a separate database connection.
-- Grant access only to the approved ERP tables.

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

-- Restrict users access to non-sensitive columns only.
GRANT SELECT (id, username)
ON TABLE public.users
TO autoparts_ai_reader;
GRANT SELECT (id, username)
ON TABLE public.users
TO autoparts_ai_reader;

DO $$
DECLARE
    role_record RECORD;
    required_table TEXT;
    required_column RECORD;
    required_tables TEXT[] := ARRAY[
        'ai_tool_runs',
        'audit_logs',
        'cash_register_movements',
        'cash_register_sessions',
        'cash_registers',
        'customers',
        'daily_closings',
        'expense_categories',
        'expenses',
        'inventory_adjustments',
        'inventory_movements',
        'products',
        'purchase_payments',
        'purchase_products',
        'purchase_return_products',
        'purchase_returns',
        'purchases',
        'sales',
        'sales_payments',
        'sales_products',
        'sales_invoice_cancellations',
        'sales_refunds',
        'sales_return_products',
        'sales_returns',
        'supplier_credit_applications',
        'supplier_credits',
        'supplier_refunds',
        'suppliers',
        'knowledge_documents',
        'knowledge_chunks'
    ];

BEGIN
    ----------------------------------------------------------------
    -- 1. Verify role existence and security attributes.
    ----------------------------------------------------------------

    SELECT *
    INTO role_record
    FROM pg_catalog.pg_roles
    WHERE rolname = 'autoparts_ai_reader';

    IF NOT FOUND THEN
        RAISE EXCEPTION
            'AI reader role autoparts_ai_reader does not exist';
    END IF;

    IF role_record.rolsuper
       OR role_record.rolcreatedb
       OR role_record.rolcreaterole
       OR role_record.rolreplication
       OR role_record.rolbypassrls
       OR NOT role_record.rolcanlogin
       OR NOT role_record.rolconnlimit >= -1
    THEN
        RAISE EXCEPTION
            'AI reader role has invalid or elevated role attributes';
    END IF;

    IF role_record.rolinherit THEN
        RAISE EXCEPTION
            'AI reader role must have NOINHERIT';
    END IF;

    ----------------------------------------------------------------
    -- 2. Verify that the role has no memberships.
    ----------------------------------------------------------------

    IF EXISTS (
        SELECT 1
        FROM pg_catalog.pg_auth_members membership
        JOIN pg_catalog.pg_roles member_role
            ON member_role.oid = membership.member
        WHERE member_role.rolname = 'autoparts_ai_reader'
    ) THEN
        RAISE EXCEPTION
            'AI reader role inherits membership from another role';
    END IF;

    ----------------------------------------------------------------
    -- 3. Verify database and schema permissions.
    ----------------------------------------------------------------

    IF NOT has_database_privilege(
        'autoparts_ai_reader',
        current_database(),
        'CONNECT'
    ) THEN
        RAISE EXCEPTION
            'AI reader role is missing CONNECT on the current database';
    END IF;

    IF NOT has_schema_privilege(
        'autoparts_ai_reader',
        'public',
        'USAGE'
    ) THEN
        RAISE EXCEPTION
            'AI reader role is missing USAGE on public schema';
    END IF;

    IF has_schema_privilege(
        'autoparts_ai_reader',
        'public',
        'CREATE'
    ) THEN
        RAISE EXCEPTION
            'AI reader role has CREATE on public schema';
    END IF;

    ----------------------------------------------------------------
    -- 4. Verify default_transaction_read_only = on.
    ----------------------------------------------------------------

    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_db_role_setting setting
        CROSS JOIN LATERAL unnest(setting.setconfig) AS config_value
        WHERE setting.setrole = (
            SELECT oid
            FROM pg_catalog.pg_roles
            WHERE rolname = 'autoparts_ai_reader'
        )
          AND setting.setdatabase = 0
          AND config_value = 'default_transaction_read_only=on'
    ) THEN
        RAISE EXCEPTION
            'AI reader role is missing default_transaction_read_only=on';
    END IF;

    ----------------------------------------------------------------
    -- 5. Verify no table-level write privileges on public tables.
    ----------------------------------------------------------------

    IF EXISTS (
        SELECT 1
        FROM pg_catalog.pg_class c
        JOIN pg_catalog.pg_namespace n
            ON n.oid = c.relnamespace
        WHERE n.nspname = 'public'
          AND c.relkind IN ('r', 'p', 'v', 'm', 'f')
          AND (
              has_table_privilege(
                  'autoparts_ai_reader',
                  c.oid,
                  'INSERT'
              )
              OR has_table_privilege(
                  'autoparts_ai_reader',
                  c.oid,
                  'UPDATE'
              )
              OR has_table_privilege(
                  'autoparts_ai_reader',
                  c.oid,
                  'DELETE'
              )
              OR has_table_privilege(
                  'autoparts_ai_reader',
                  c.oid,
                  'TRUNCATE'
              )
              OR has_table_privilege(
                  'autoparts_ai_reader',
                  c.oid,
                  'REFERENCES'
              )
              OR has_table_privilege(
                  'autoparts_ai_reader',
                  c.oid,
                  'TRIGGER'
              )
          )
    ) THEN
        RAISE EXCEPTION
            'AI reader role has one or more table-level write privileges';
    END IF;

    ----------------------------------------------------------------
    -- 6. Verify no sequence privileges.
    ----------------------------------------------------------------

    IF EXISTS (
        SELECT 1
        FROM pg_catalog.pg_class c
        JOIN pg_catalog.pg_namespace n
            ON n.oid = c.relnamespace
        WHERE n.nspname = 'public'
          AND c.relkind = 'S'
          AND (
              has_sequence_privilege(
                  'autoparts_ai_reader',
                  c.oid,
                  'USAGE'
              )
              OR has_sequence_privilege(
                  'autoparts_ai_reader',
                  c.oid,
                  'SELECT'
              )
              OR has_sequence_privilege(
                  'autoparts_ai_reader',
                  c.oid,
                  'UPDATE'
              )
          )
    ) THEN
        RAISE EXCEPTION
            'AI reader role has sequence privileges';
    END IF;

    ----------------------------------------------------------------
    -- 7. Verify all required AI-tool tables exist and are readable.
    ----------------------------------------------------------------

    FOREACH required_table IN ARRAY required_tables LOOP

        IF to_regclass(
            format('%I.%I', 'public', required_table)
        ) IS NULL THEN
            RAISE EXCEPTION
                'Required AI reader table public.% is missing',
                required_table;
        END IF;

        IF NOT has_table_privilege(
            'autoparts_ai_reader',
            format('%I.%I', 'public', required_table),
            'SELECT'
        ) THEN
            RAISE EXCEPTION
                'AI reader role is missing SELECT on public.%',
                required_table;
        END IF;

    END LOOP;

    ----------------------------------------------------------------
    -- 8. Verify users table has no table-level SELECT.
    ----------------------------------------------------------------

    IF to_regclass('public.users') IS NULL THEN
        RAISE EXCEPTION
            'Required table public.users is missing';
    END IF;

    IF has_table_privilege(
        'autoparts_ai_reader',
        'public.users',
        'SELECT'
    ) THEN
        RAISE EXCEPTION
            'AI reader role has table-level SELECT on users';
    END IF;

    ----------------------------------------------------------------
    -- 9. Verify users only exposes id and username.
    ----------------------------------------------------------------

    IF NOT has_column_privilege(
        'autoparts_ai_reader',
        'public.users',
        'id',
        'SELECT'
    ) THEN
        RAISE EXCEPTION
            'AI reader role is missing SELECT on users.id';
    END IF;

    IF NOT has_column_privilege(
        'autoparts_ai_reader',
        'public.users',
        'username',
        'SELECT'
    ) THEN
        RAISE EXCEPTION
            'AI reader role is missing SELECT on users.username';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM information_schema.columns c
        WHERE c.table_schema = 'public'
          AND c.table_name = 'users'
          AND c.column_name NOT IN ('id', 'username')
          AND has_column_privilege(
              'autoparts_ai_reader',
              'public.users',
              c.column_name,
              'SELECT'
          )
    ) THEN
        RAISE EXCEPTION
            'AI reader role can SELECT sensitive users columns';
    END IF;

    ----------------------------------------------------------------
    -- 10. Verify restricted catalogue and settings columns.
    ----------------------------------------------------------------

    FOR required_column IN
        SELECT *
        FROM (
            VALUES
                ('product_brands', 'id'),
                ('product_brands', 'name'),
                ('product_brands', 'description'),
                ('product_brands', 'active'),

                ('product_categories', 'id'),
                ('product_categories', 'name'),
                ('product_categories', 'description'),
                ('product_categories', 'active'),

                ('tax_rates', 'tax_name'),
                ('tax_rates', 'gst_rate'),
                ('tax_rates', 'cgst_rate'),
                ('tax_rates', 'sgst_rate'),
                ('tax_rates', 'igst_rate'),
                ('tax_rates', 'effective_from'),
                ('tax_rates', 'effective_to'),
                ('tax_rates', 'active'),

                ('roles', 'name'),
                ('roles', 'description'),
                ('roles', 'created_at'),

                ('permissions', 'module'),
                ('permissions', 'code'),
                ('permissions', 'name'),
                ('permissions', 'description'),
                ('permissions', 'action'),
                ('permissions', 'enabled'),

                ('business_profile_settings', 'business_name'),
                ('business_profile_settings', 'legal_name'),
                ('business_profile_settings', 'gstin'),
                ('business_profile_settings', 'pan'),
                ('business_profile_settings', 'registered_address'),
                ('business_profile_settings', 'shop_address'),
                ('business_profile_settings', 'city'),
                ('business_profile_settings', 'state'),
                ('business_profile_settings', 'state_code'),
                ('business_profile_settings', 'pincode'),
                ('business_profile_settings', 'phone'),
                ('business_profile_settings', 'email'),
                ('business_profile_settings', 'currency'),
                ('business_profile_settings', 'time_zone'),

                ('invoice_document_settings', 'invoice_prefix'),
                ('invoice_document_settings', 'number_padding'),
                ('invoice_document_settings', 'fy_reset_policy'),
                ('invoice_document_settings', 'print_page_size'),
                ('invoice_document_settings', 'copy_count'),
                ('invoice_document_settings', 'show_gst_breakdown'),
                ('invoice_document_settings', 'show_hsn_sac'),
                ('invoice_document_settings', 'terms_and_conditions'),
                ('invoice_document_settings', 'footer_text'),

                ('financial_year_settings', 'fy_label'),
                ('financial_year_settings', 'start_date'),
                ('financial_year_settings', 'end_date'),
                ('financial_year_settings', 'period_lock_date'),
                ('financial_year_settings', 'prevent_locked_period_edits'),
                ('financial_year_settings', 'is_current')
        ) AS required_columns(table_name, column_name)
    LOOP

        IF to_regclass(
            format('%I.%I', 'public', required_column.table_name)
        ) IS NULL THEN
            RAISE EXCEPTION
                'Required restricted table public.% is missing',
                required_column.table_name;
        END IF;

        IF NOT EXISTS (
            SELECT 1
            FROM information_schema.columns c
            WHERE c.table_schema = 'public'
              AND c.table_name = required_column.table_name
              AND c.column_name = required_column.column_name
        ) THEN
            RAISE EXCEPTION
                'Required column public.%.% is missing',
                required_column.table_name,
                required_column.column_name;
        END IF;

        IF NOT has_column_privilege(
            'autoparts_ai_reader',
            format(
                '%I.%I',
                'public',
                required_column.table_name
            ),
            required_column.column_name,
            'SELECT'
        ) THEN
            RAISE EXCEPTION
                'AI reader is missing SELECT on public.%.%',
                required_column.table_name,
                required_column.column_name;
        END IF;

    END LOOP;

    ----------------------------------------------------------------
    -- 11. Verify restricted tables do not have table-level SELECT.
    ----------------------------------------------------------------

    IF EXISTS (
        SELECT 1
        FROM unnest(ARRAY[
            'product_brands',
            'product_categories',
            'tax_rates',
            'roles',
            'permissions',
            'business_profile_settings',
            'invoice_document_settings',
            'financial_year_settings'
        ]) AS restricted_table(table_name)
        WHERE has_table_privilege(
            'autoparts_ai_reader',
            format('public.%I', restricted_table.table_name),
            'SELECT'
        )
    ) THEN
        RAISE EXCEPTION
            'Restricted catalogue/settings tables must use column-level SELECT only';
    END IF;

    RAISE NOTICE
        'PASS: AI reader role security and permissions verification completed successfully.';

END
$$;

-- Deployment verification evidence.
-- This reports the AI reader's privileges, not the Flyway connection user.

SELECT
    'autoparts_ai_reader' AS verified_role,
    current_database() AS verified_database,

    has_database_privilege(
        'autoparts_ai_reader',
        current_database(),
        'CONNECT'
    ) AS database_connect,

    has_schema_privilege(
        'autoparts_ai_reader',
        'public',
        'USAGE'
    ) AS public_schema_usage,

    has_schema_privilege(
        'autoparts_ai_reader',
        'public',
        'CREATE'
    ) AS public_schema_create,

    has_table_privilege(
        'autoparts_ai_reader',
        'public.users',
        'SELECT'
    ) AS users_table_select,

    has_column_privilege(
        'autoparts_ai_reader',
        'public.users',
        'id',
        'SELECT'
    ) AS users_id_select,

    has_column_privilege(
        'autoparts_ai_reader',
        'public.users',
        'username',
        'SELECT'
    ) AS users_username_select;
