# Autoparts ERP AI – Business Tool Hardening Patch

## Scope

This patch revises the five supplied business-tool classes only:

- `BusinessOperation.java`
- `BusinessQueryPlan.java`
- `BusinessQueryPlanner.java`
- `BusinessToolResult.java`
- `ErpBusinessToolService.java`

Place all five files under:

`src/main/java/com/autoparts/erp/ai/business/`

The existing package names and `BusinessOperation` constants are preserved.

## Improvements

### Query planning
- Bounds question and conversation-history input before sending it to the model.
- Treats the prompt and history as untrusted data.
- Parses a JSON object with explicit field/type validation.
- Rejects unknown JSON fields and invalid dates.
- Converts unknown/unsupported model operations to `UNSUPPORTED`.
- Logs planner failures and uses the existing conservative deterministic fallback.
- Keeps SQL generation out of the model.

### Query plan
- Enforces required operation, bounded search terms and payment-method values.
- Rejects control characters.
- Enforces a strict limit range of 1–100.
- Validates date order and caps a fully specified date range at two years.
- Keeps `UNSUPPORTED` non-executable.

### Business tool execution
- Verifies required dependencies and authenticated subject.
- Verifies every executable enum operation has a permission mapping at startup.
- Rejects `UNSUPPORTED` before database execution.
- Keeps SQL statements fixed and parameterized.
- Uses the dedicated `aiToolNamedParameterJdbcTemplate` qualifier.
- Adds safe database-failure logging without logging search terms or result data.
- Fixes customer-balance grouping so invoices for one customer are not split merely because a stored invoice customer-name snapshot differs.
- Applies requested date filters to cash-session status queries.

### Result model
- Defensively copies result rows and maps.
- Preserves nullable SQL column values.
- Returns an immutable result envelope.

## Important integration notes

1. This patch preserves the SQL table and column names supplied in the uploaded source. It does not prove that those names match the live PostgreSQL schema.
2. The permission query assumes the existing `users`, `user_roles`, `roles`, `permissions`, and `role_permissions` schema and the `ADMIN` role convention.
3. The `aiToolNamedParameterJdbcTemplate` must be configured with a database account that has read-only permissions for the required ERP tables. Application-level permissions alone are not a substitute for database least privilege.
4. This patch does not implement tenant/company scoping. If the ERP is multi-tenant or supports multiple branches, tenant/branch predicates must be added to every relevant query and derived from trusted authenticated context, never from the LLM plan.
5. `SALES_SUMMARY`, `PURCHASE_SUMMARY`, stock valuation and other aggregates retain the existing business definitions. Confirm the status filters, date semantics, returns/refunds treatment, and accounting rules with the ERP domain owner.
6. The customer-balance grouping correction assumes `customers.id` uniquely identifies a customer and that `sales.customer_id` is the customer relationship.
7. The planner fallback recognizes only a subset of natural-language date expressions. Unsupported or ambiguous date ranges should be clarified rather than guessed.
8. A local `ChatClient` planner failure can trigger deterministic fallback. Review whether your product policy prefers failing closed with `UNSUPPORTED` instead of fallback for all planner errors.

## Verification

After replacing the files, run:

```powershell
.\mvnw.cmd clean test
```

Then run integration tests against a non-production PostgreSQL database with representative fixtures for:
- each operation and its required permission;
- missing/disabled users and roles;
- unsupported operations;
- malformed model JSON and unknown enum values;
- date boundaries and maximum limits;
- customer balances for invoices with inconsistent name snapshots;
- cash-session date filters;
- database permission denial and read-only credentials.

This archive has been statically inspected for the intended files and operation catalog. It has **not** been compiled or tested against the complete ERP repository.
