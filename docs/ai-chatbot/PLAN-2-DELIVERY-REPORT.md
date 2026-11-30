# Plan 2 — ERP business tools delivery

## Source baseline
Latest user-uploaded archive: `autoparts-erp(20261129-170024).zip`

## Implementation
- Added a fixed Java business-operation catalogue with 30 supported ERP query operations plus an explicit `UNSUPPORTED` route.
- Added Spring AI structured request planning with enum validation and deterministic fallback classification.
- Added a read-only ERP tool service with fixed SQL statements and bound parameters only.
- Added live database-backed permission checks using `users`, `user_roles`, `roles`, `role_permissions`, and enabled `permissions`; stale JWT role claims do not independently grant tool access.
- Passed authenticated user context from `ChatApplicationService` through the orchestrator to the tool service.
- Added bounded row limits (1–100), a two-year maximum explicit date range, AI reader query timeout and max-row enforcement.
- Reused the dedicated AI reader datasource and changed the named-parameter template to wrap the bounded `JdbcTemplate`, preserving timeout and max-row settings.
- Added production startup guard: AI reader username must differ from the primary application database username.
- Added configuration placeholders for `AI_TOOL_DB_URL`, `AI_TOOL_DB_USERNAME`, and `AI_TOOL_DB_PASSWORD`.
- Added least-privilege PostgreSQL grant script and Plan 2 architecture/coverage documentation.

## Supported operations
Product lookup/count, category/brand lookup, low stock, inventory valuation, inventory movement history, sales summary, sales invoice lookup, top-selling products, sales payment breakdown, purchase summary, purchase invoice lookup, purchase payment breakdown, customer lookup/count, customer outstanding balances, supplier lookup/count, expense summary, sales returns, sales refunds, sales invoice cancellations, purchase returns, supplier credits, cash session status/summary, daily closing, GST rates, and audit search.

## Tests
- Kept the current Plan 1 tests that target existing source classes.
- Added `BusinessQueryPlanTest` and `ErpBusinessToolServiceTest`.
- Updated `ChatApplicationServiceTest` for the authenticated context passed to orchestration.
- Updated `AiToolJdbcWiringTest` to assert that the AI named-parameter template retains timeout and max-row settings.
- Removed stale tests from the deleted legacy AI/RAG/graph implementation that imported classes no longer present in the fresh package.
- Current AI test classes: 9.

## Static verification
- `pom.xml` parses as XML.
- Dependency-free new value types compile with the available JDK.
- Every referenced ERP table was found in the project's Flyway migration history (including renamed tables).
- No LangGraph4j/LangGraph/CompiledGraph/legacy graph symbols in production Java, test Java, or `pom.xml`.
- No remaining test imports refer to missing AI package types.

## Not verified
Full Maven compilation and tests were **not run successfully**. The environment has Java 21 while the project requires Java 25, and the Maven wrapper could not download Maven 3.10.0 from Maven Central. Run on the project's Java 25 development machine:

```powershell
java -version
.\\mvnw.cmd clean test
```

## Important scope boundaries
- Plan 2 runs one registered business operation per user turn. Cross-domain multi-operation analysis is not yet included.
- Only supported operations return live figures. Unsupported business questions receive an explicit scope response; the assistant must not invent values.
- Company policy/SOP retrieval, PostgreSQL embeddings/hybrid RAG, citation validation and document-level authorization remain Plan 3.
- The SQL grant script must be run by a database administrator after creating the dedicated read-only login role. The script intentionally does not create a password.
