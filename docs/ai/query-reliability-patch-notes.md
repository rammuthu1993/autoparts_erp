# ERP AI query reliability patch

## Changes in this patch

1. `BusinessQueryPlanner.dateRange` now supports:
   - `this week` / `week to date`: Monday through the current business date.
   - `last week`: the complete previous Monday-Sunday business week.
   - Uses `Asia/Kolkata` business timezone.
2. `BusinessQueryPlannerRoutingTest` adds regression coverage for both weekly ranges.
3. `ChatOrchestrator` returns a specific, truthful empty-state response for LOW_STOCK when the query succeeds but returns no rows.
4. The current project already includes column-level SELECT grants for `product_brands` and `product_categories` in `docs/sql/create-ai-readonly-role.sql`; keep the database role provisioned from this current script. Do not grant table-wide access to these tables.

## Important diagnosis

- `Which products are running low on stock?` is routed to `LOW_STOCK`. An empty result means the query found no active products whose available quantity (`qty - quarantine_qty - scrap_qty`, floored at zero) is less than or equal to `minimum_stock`. This is not itself a SQL failure.
- `total sales this week` is routed to `SALES_SUMMARY`. Before this patch, `dateRange` did not implement week expressions, so the SQL plan had null date bounds and could accidentally query all completed sales. This patch supplies the week-to-date bounds.
- The uploaded evidence does not include the exception stack trace for the latest HTTP 500. Therefore its exact database/provider cause cannot be asserted or safely patched from the request/response alone.

## Verification

Run from the project root in PowerShell:

```powershell
.\\mvnw.cmd -Dtest=BusinessQueryPlannerRoutingTest test
.\\mvnw.cmd clean test
```

Maven execution was attempted in this environment, but Maven Wrapper could not download Maven 3.10.0 from Maven Central. Compilation and tests are therefore NOT verified.

## Production follow-up checklist

- Apply/verify the current `docs/sql/create-ai-readonly-role.sql` grants as a database administrator.
- Verify the effective AI datasource user is `autoparts_ai_reader`.
- For any remaining 500, capture the complete server exception for that request (root `Caused by` and SQLState). Do not treat a generic HTTP 500 response as enough to infer the cause.
- Validate each registered operation against the actual PostgreSQL schema and the business permission code mapping before enabling it in production.
