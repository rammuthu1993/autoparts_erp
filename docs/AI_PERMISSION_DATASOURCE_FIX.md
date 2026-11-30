# AI permission-check datasource fix

## Root cause

The AI business service was executing its permission lookup against
`aiToolNamedParameterJdbcTemplate`, which is backed by the restricted
`autoparts_ai_reader` PostgreSQL role. That role intentionally has no SELECT
permission on `public.permissions`, `public.roles`, `public.user_roles`, or
`public.role_permissions`. PostgreSQL therefore rejected the permission lookup
before the stock query could execute.

## Change

`ErpBusinessToolService` now has two explicitly qualified JDBC templates:

- `aiToolNamedParameterJdbcTemplate`: executes only fixed, read-only ERP business
  queries against the dedicated AI reader connection.
- `namedParameterJdbcTemplate`: executes the fixed permission-check query using
  the primary application datasource, which already owns the application's
  authorization-table access.

The AI reader role is not granted access to permission tables. Do not fix this
by granting broad SELECT privileges to `autoparts_ai_reader`.

## Verify

1. Confirm `spring.datasource.*` points to the application datasource.
2. Confirm `app.ai.datasource.*` points to `autoparts_ai_reader`.
3. Restart the application.
4. Submit `Show the current stock of GAP-000001` with a valid authenticated token.
5. If the caller lacks `INVENTORY.VIEW`, expect an authorization-denied response,
   not HTTP 500.
6. If authorized, the service should proceed to the fixed stock lookup SQL.

## Security boundary

The permission query is fixed application SQL and receives the authenticated
username plus the required permission code as bound parameters. Business
report SQL remains on the read-only datasource. This preserves least-privilege
access for the AI reader.
