-- Run as the database owner/administrator on autoparts_erp.
-- Repairs the existing autoparts_ai_reader role without granting table-wide access.
-- These columns are required by PRODUCT_SEARCH, BRAND_LIST and CATEGORY_LIST.
GRANT SELECT (id, name, description, active)
    ON TABLE public.product_brands TO autoparts_ai_reader;

GRANT SELECT (id, name, description, active)
    ON TABLE public.product_categories TO autoparts_ai_reader;

-- Confirm the role can read only the approved columns.
SELECT
    has_column_privilege('autoparts_ai_reader', 'public.product_brands', 'id', 'SELECT') AS brand_id,
    has_column_privilege('autoparts_ai_reader', 'public.product_brands', 'name', 'SELECT') AS brand_name,
    has_column_privilege('autoparts_ai_reader', 'public.product_categories', 'id', 'SELECT') AS category_id,
    has_column_privilege('autoparts_ai_reader', 'public.product_categories', 'name', 'SELECT') AS category_name,
    has_table_privilege('autoparts_ai_reader', 'public.product_brands', 'SELECT') AS brand_table_select,
    has_table_privilege('autoparts_ai_reader', 'public.product_categories', 'SELECT') AS category_table_select;
-- Expected: first four columns TRUE; last two FALSE.
