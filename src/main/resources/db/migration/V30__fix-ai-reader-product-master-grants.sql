
-- V30__fix_ai_reader_product_master_grants.sql
--
-- Grants only the required columns on product masters,
-- tax, roles, permissions, and settings tables.
--
-- Executed automatically by Flyway.

-- Ensure the role exists before granting permissions.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_catalog.pg_roles
        WHERE rolname = 'autoparts_ai_reader'
    ) THEN
        RAISE EXCEPTION
            'autoparts_ai_reader does not exist. V29 must run first.';
    END IF;
END
$$;

-- Database and schema access.
GRANT CONNECT ON DATABASE autoparts_erp
    TO autoparts_ai_reader;

GRANT USAGE ON SCHEMA public
    TO autoparts_ai_reader;

-- Remove previous direct privileges on restricted tables.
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

-- Product brands.
GRANT SELECT (
    id,
    name,
    description,
    active
)
ON TABLE public.product_brands
TO autoparts_ai_reader;

-- Product categories.
GRANT SELECT (
    id,
    name,
    description,
    active
)
ON TABLE public.product_categories
TO autoparts_ai_reader;

-- Tax rates.
GRANT SELECT (
    tax_name,
    gst_rate,
    cgst_rate,
    sgst_rate,
    igst_rate,
    effective_from,
    effective_to,
    active
)
ON TABLE public.tax_rates
TO autoparts_ai_reader;

-- Roles.
GRANT SELECT (
    name,
    description,
    created_at
)
ON TABLE public.roles
TO autoparts_ai_reader;

-- Permissions.
GRANT SELECT (
    module,
    code,
    name,
    description,
    action,
    enabled
)
ON TABLE public.permissions
TO autoparts_ai_reader;

-- Business profile settings.
GRANT SELECT (
    business_name,
    legal_name,
    gstin,
    pan,
    registered_address,
    shop_address,
    city,
    state,
    state_code,
    pincode,
    phone,
    email,
    currency,
    time_zone
)
ON TABLE public.business_profile_settings
TO autoparts_ai_reader;

-- Invoice document settings.
GRANT SELECT (
    invoice_prefix,
    number_padding,
    fy_reset_policy,
    print_page_size,
    copy_count,
    show_gst_breakdown,
    show_hsn_sac,
    terms_and_conditions,
    footer_text
)
ON TABLE public.invoice_document_settings
TO autoparts_ai_reader;

-- Financial year settings.
GRANT SELECT (
    fy_label,
    start_date,
    end_date,
    period_lock_date,
    prevent_locked_period_edits,
    is_current
)
ON TABLE public.financial_year_settings
TO autoparts_ai_reader;
