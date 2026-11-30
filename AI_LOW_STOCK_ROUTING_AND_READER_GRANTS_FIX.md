# AI low-stock routing and reader-grant fix

## Findings from the supplied runtime log

1. `Which products are running low on stock?` was routed as `PRODUCT_SEARCH`, not `LOW_STOCK`.
   The deterministic router recognized `low stock` but not the natural-language phrases
   `running low on stock`, `low on stock`, or `running out of stock`.
2. The `PRODUCT_SEARCH` SQL joins `product_brands` and `product_categories`, but the
   current `docs/sql/create-ai-readonly-role.sql` allowlist omitted those two master tables.
   PostgreSQL therefore correctly rejected the AI reader's query with
   `permission denied for table product_brands`.

## Source changes

- `BusinessQueryPlanner` now recognizes low-stock phrase variants before broad product routing.
- `BusinessQueryPlannerRoutingTest` includes the reported exact question, with old product
  conversation context present, and asserts `LOW_STOCK`.
- `docs/sql/create-ai-readonly-role.sql` now grants only `(id, name, description, active)`
  on product brands/categories, not table-wide SELECT.
- `docs/sql/verify-ai-tool-role.sql` verifies the required columns and rejects table-wide
  SELECT on these two tables.
- `docs/sql/fix-ai-reader-product-master-grants.sql` repairs an already-provisioned role
  without rerunning the full provisioning script.

## Apply the database permission repair

Connect to `autoparts_erp` as the database owner/admin and execute:

```sql
GRANT SELECT (id, name, description, active)
    ON TABLE public.product_brands TO autoparts_ai_reader;
GRANT SELECT (id, name, description, active)
    ON TABLE public.product_categories TO autoparts_ai_reader;
```

Then connect as `autoparts_ai_reader` and run `docs/sql/verify-ai-tool-role.sql`.

Do not grant `SELECT ON ALL TABLES`, do not grant access to auth tables, and do not use
the application database role for AI business-data reads.

## Expected behavior

- `Which products are running low on stock?` -> `LOW_STOCK`, which queries products only
  and does not require brand/category access.
- `Search products ...` -> `PRODUCT_SEARCH`; its joins now have the minimal required
  column-level privileges.
- Brand/category catalogue queries can read their approved display columns.

## Verification status

Source and SQL regression changes are included. Maven tests and live PostgreSQL permission
verification have not been run in this environment.
