# Dynamic ERP SQL compiler and executor — Phase 3

This phase adds a bounded SQL compiler and a permission-checked read executor.
It is intentionally separate from the legacy operation-based path until
integration and regression tests are completed.

## Components

- `DynamicBusinessSqlCompiler`: compiles the structured query plan into SQL.
- `DynamicBusinessQueryExecutor`: re-discovers schema, checks user permissions,
  compiles the query, and executes it using the AI read-only JDBC template.
- `DynamicBusinessQueryResult`: returns result rows and query metadata.

## Security

1. The LLM never supplies SQL.
2. Identifiers are resolved against the fresh metadata snapshot and quoted.
3. User values are bound through `MapSqlParameterSource`.
4. Aggregations, filter operators, sort directions, and limits are bounded.
5. Joins use discovered foreign-key metadata only.
6. Permission checks use the primary authorization datasource; business reads
   use only `aiToolNamedParameterJdbcTemplate`.
7. Unknown business tables fail closed unless an explicit permission mapping
   exists in `DynamicBusinessQueryExecutor.permissionForTable`.

## Current limitations

- This phase supports direct foreign-key joins among the selected tables.
  Multi-hop joins through unselected bridge tables need a dedicated join-path
  planner in a later phase.
- `IN` values are comma-separated strings; `BETWEEN` values use `lower|upper`.
- It returns raw result rows; answer formatting and safe conversational
  integration are a subsequent phase.
- This executor is not yet wired into `ChatOrchestrator`. The legacy operation
  flow remains unchanged until end-to-end integration tests verify routing,
  permission behavior, and response generation.
- Business table permission mapping is deliberately explicit and fail-closed.
  Review each real table name and permission code against the ERP permission
  catalogue before enabling this path in production.
