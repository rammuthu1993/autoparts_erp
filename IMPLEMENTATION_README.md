# Autoparts ERP AI Assistant – First Implementation Slice

## Implemented
1. Added a `SALES_TREND` business intent for daily, weekly, monthly and yearly sales trend questions.
2. Added deterministic granularity extraction and explicit ISO date-range extraction.
3. Routed `SALES_TREND` through the existing LangGraph4j tool execution path.
4. Added a read-only SQL tool method in `ReportLookupTool`, using the existing `aiToolJdbcTemplate`, server-side execution context and ADMIN/MANAGER authorization.
5. Added zero-filled date buckets and metrics for completed-sales revenue, invoice count, average invoice value, collections and outstanding.
6. Added deterministic response formatting with explicit metric definitions.
7. Added classifier tests for all four granularities and explicit date ranges.
8. Added four sales-trend starter prompts in the Angular AI Assistant.
9. Added a capability implementation note.

## Important scope boundary
This is the first working implementation slice, not the complete transformation from the audit. It does not yet implement every business domain, multi-tool planner, customer/supplier statements, receivables/payables ageing, structured chart payloads or the full evaluation suite.

## Build verification
A Maven compile/test was attempted in the build environment. It could not complete because the Maven wrapper attempted to download Maven 3.10.0 from Maven Central and network access was unavailable. No successful build or test result is claimed.

Run locally from the backend project directory on your Windows machine:
```powershell
.\mvnw.cmd -Dtest=ErpAiIntentClassifierTest test
.\mvnw.cmd clean test
```

Then verify with a live database using ADMIN and MANAGER accounts:
- Show daily sales trend
- Show weekly sales trend
- Show monthly sales trend
- Show yearly sales trend
- Show weekly sales trend from 2026-01-01 to 2026-03-31
- Verify only COMPLETED sales are included
- Verify empty buckets return zero values
- Verify CASHIER is denied
- Verify date range validation
