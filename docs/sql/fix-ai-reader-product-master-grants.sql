-- Run as the database owner/administrator on autoparts_erp.
-- Repairs the existing autoparts_ai_reader role without granting table-wide access.
-- These columns are required by registered read-only ERP tools. Keep these
-- grants column-scoped where the query does not need the whole table.
REVOKE ALL PRIVILEGES ON TABLE
    public.product_brands,
    public.product_categories,
    public.tax_rates,
    public.roles,
    public.permissions,
    public.business_profile_settings,
    public.invoice_document_settings,
    public.financial_year_settings
FROM autoparts_ai_reader;

GRANT SELECT (id, name, description, active)
    ON TABLE public.product_brands TO autoparts_ai_reader;

GRANT SELECT (id, name, description, active)
    ON TABLE public.product_categories TO autoparts_ai_reader;

GRANT SELECT (tax_name, gst_rate, cgst_rate, sgst_rate, igst_rate,
              effective_from, effective_to, active)
    ON TABLE public.tax_rates TO autoparts_ai_reader;
GRANT SELECT (name, description, created_at)
    ON TABLE public.roles TO autoparts_ai_reader;
GRANT SELECT (module, code, name, description, action, enabled)
    ON TABLE public.permissions TO autoparts_ai_reader;
GRANT SELECT (business_name, legal_name, gstin, pan, registered_address, shop_address,
              city, state, state_code, pincode, phone, email, currency, time_zone)
    ON TABLE public.business_profile_settings TO autoparts_ai_reader;
GRANT SELECT (invoice_prefix, number_padding, fy_reset_policy, print_page_size, copy_count,
              show_gst_breakdown, show_hsn_sac, terms_and_conditions, footer_text)
    ON TABLE public.invoice_document_settings TO autoparts_ai_reader;
GRANT SELECT (fy_label, start_date, end_date, period_lock_date,
              prevent_locked_period_edits, is_current)
    ON TABLE public.financial_year_settings TO autoparts_ai_reader;

-- Confirm required columns are readable without granting table-level access
-- to product masters, tax, roles, permissions, or settings.
SELECT
    has_column_privilege('autoparts_ai_reader', 'public.product_brands', 'id', 'SELECT') AS brand_id,
    has_column_privilege('autoparts_ai_reader', 'public.product_brands', 'name', 'SELECT') AS brand_name,
    has_column_privilege('autoparts_ai_reader', 'public.product_categories', 'id', 'SELECT') AS category_id,
    has_column_privilege('autoparts_ai_reader', 'public.product_categories', 'name', 'SELECT') AS category_name,
    has_column_privilege('autoparts_ai_reader', 'public.tax_rates', 'gst_rate', 'SELECT') AS tax_rate,
    has_column_privilege('autoparts_ai_reader', 'public.roles', 'name', 'SELECT') AS role_name,
    has_column_privilege('autoparts_ai_reader', 'public.permissions', 'code', 'SELECT') AS permission_code,
    has_column_privilege('autoparts_ai_reader', 'public.business_profile_settings', 'business_name', 'SELECT') AS business_name,
    has_column_privilege('autoparts_ai_reader', 'public.invoice_document_settings', 'invoice_prefix', 'SELECT') AS invoice_prefix,
    has_column_privilege('autoparts_ai_reader', 'public.financial_year_settings', 'fy_label', 'SELECT') AS financial_year,
    has_table_privilege('autoparts_ai_reader', 'public.product_brands', 'SELECT') AS brand_table_select,
    has_table_privilege('autoparts_ai_reader', 'public.product_categories', 'SELECT') AS category_table_select;
-- Expected: first ten columns TRUE; last two FALSE.
