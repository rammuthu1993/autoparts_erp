# Plan 2 — Secure ERP business-data tools

## Scope
Plan 2 adds a fixed, allow-listed set of read-only business queries to the Plan 1 chatbot. It does not add arbitrary SQL generation, mutations, or RAG. The LLM may classify a request into a closed Java enum and summarize rows returned by the backend. Unsupported ERP questions are rejected with an explicit scope message instead of being misrouted to an unrelated query. It cannot provide SQL or access the database directly.

## Runtime flow
1. Authenticated request reaches `ChatApplicationService`.
2. `AiUserContext` is passed to `ChatOrchestrator`.
3. `IntentUnderstandingService` classifies the request.
4. `BusinessQueryPlanner` maps ERP requests to a closed `BusinessOperation` enum. Model output is parsed and validated; a deterministic keyword fallback is available.
5. `ErpBusinessToolService` checks the user's exact permission code.
6. The service executes a static SQL statement using bound parameters through `aiToolNamedParameterJdbcTemplate`.
7. `ChatOrchestrator` gives only verified result rows to Spring AI for wording. The model is instructed not to invent or extrapolate values.

## Implemented query operations
| Operation | Data source | Permission |
|---|---|---|
| Product search/count | products, brands, categories | PRODUCTS.VIEW |\n| Category and brand lists | product_categories, product_brands | CATEGORIES.VIEW / BRANDS.VIEW |
| Low stock | products.qty, minimum_stock, quarantine_qty, scrap_qty | INVENTORY.VIEW |
| Stock valuation | products stored purchase/selling prices | INVENTORY.VIEW |
| Inventory movements | inventory_movements, products | INVENTORY.VIEW |
| Sales summary and invoice lookup | completed sales invoices | SALES.VIEW |
| Top-selling products | sales_products + completed sales | SALES.VIEW |
| Sales payment breakdown | sales_payments | SALES.VIEW |
| Purchase summary and invoice lookup | received purchases | PURCHASES.VIEW |
| Purchase payment breakdown | purchase_payments | PURCHASES.PAYMENT_VIEW |
| Customer search/count | customers | CUSTOMERS.VIEW |
| Customer outstanding balances | completed sales + customers | CUSTOMERS.LEDGER_VIEW |
| Supplier search/count | suppliers | SUPPLIERS.VIEW |
| Expense summary | active expenses | EXPENSES.VIEW |
| Sales return/refund/cancellation records | sales_returns, sales_refunds, sales_invoice_cancellations | SALES_RETURNS.VIEW / SALES.VIEW |
| Purchase return totals | purchase_returns | PURCHASE_RETURNS.VIEW |
| Supplier credit totals | supplier_credits/applications/refunds | SUPPLIERS.LEDGER_VIEW |
| Cash session status/summary | cash_register_sessions/registers | CASH_REGISTER.VIEW |
| Daily closing summary | daily_closings | DAILY_CLOSING.VIEW |
| GST rates | tax_rates | TAX_RATES.VIEW |
| Audit search | audit_logs | AUDIT_LOGS.VIEW |

## Security boundaries
- No LLM-generated SQL.\n- Permission checks are resolved live from `users`, `user_roles`, `roles`, `role_permissions`, and enabled `permissions`; JWT role claims alone do not grant tool access.
- No user input is concatenated into SQL. Search terms, dates, payment method and limit are bound parameters.
- Every operation has an explicit permission requirement; `ROLE_ADMIN` / `ADMIN` is the only broad bypass.
- Query operations are SELECT-only and use the dedicated AI datasource.
- `JdbcTemplate` timeout and max-row limits are retained when constructing the named-parameter template.
- Request limit is clamped to 1–100. Explicit date ranges are limited to two years.
- No create/update/delete/approve/refund/payment tools are registered.

## PostgreSQL production configuration
Use a separate database role for `AI_TOOL_DB_USERNAME`, never the ERP application's owner/superuser. Grant only `CONNECT`, schema `USAGE`, and `SELECT` on the business tables above plus `users`, `user_roles`, `roles`, `role_permissions`, and `permissions` for live permission checks. Do not grant `INSERT`, `UPDATE`, `DELETE`, `TRUNCATE`, `CREATE`, or ownership. The Hikari pool is also configured read-only, but database grants are the actual security boundary.

Environment variables:
- `AI_TOOL_DB_URL`
- `AI_TOOL_DB_USERNAME`
- `AI_TOOL_DB_PASSWORD`
- `AI_TOOL_QUERY_TIMEOUT_SECONDS` (default 15)
- `AI_TOOL_MAX_ROWS` (default 100)

For local development the properties fall back to the main datasource variables for compatibility. Configure the separate read-only account before enabling this in production.

## Known limitations / next stage
- One business operation is executed per user turn. Cross-domain composite questions and multi-step analytical comparisons are a later extension.
- Natural-language date interpretation relies on the structured planner. If no dates are extracted, the query uses all available history (except live current-state queries).
- Customer balance is based on outstanding balances stored on completed sales invoices; it is not a full accounting ledger.
- Stock valuation is a quantity × stored price estimate, not a GAAP/IFRS inventory accounting valuation.
- Company policy/SOP knowledge retrieval, embeddings, citations, and document access control remain Plan 3 (PostgreSQL RAG).
