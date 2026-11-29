# Autoparts ERP AI Assistant – Lightweight Spring AI Implementation

Date: 2026-11-29

## What changed

The chat endpoint now uses a direct Spring AI orchestration path:

`AiAssistantController -> AiAssistantService -> BusinessAssistantEngine -> AiRequestUnderstandingService -> AiIntentPlanValidator -> AiOperationExecutor -> AiToolExecutionService -> AiToolRegistry -> existing read-only ERP lookup tools -> BusinessResponseFormatter`.

There is no graph execution engine in this path.

### LangGraph4j removal
- Removed `langgraph4j-springai-agentexecutor` from `pom.xml`.
- Removed `ErpAiAgentService`, `ErpAiGraphWorkflow`, `ErpAiGraphState`, `ErpAiGraphNodes`, and `ErpAiHybridIntentRouter`.
- Removed graph-specific integration tests that directly depended on graph APIs.
- Refactored the live grounded-answer evaluation to use `KnowledgeGroundedAnswerService` directly. The evaluation controller remains available.

### Lightweight runtime added
- `BusinessAssistantEngine`: synchronous orchestrator, timeout, cancellation, conversation-level concurrency guard.
- `BusinessResponseFormatter`: deterministic response formatting from actual tool results.
- `BusinessDateRangeResolver`: common relative periods and business timezone/financial year settings.

### Existing Spring AI operation path connected
Previously, the structured request-understanding and operation-execution classes were present but not called by the main chat endpoint. `AiAssistantService` now invokes them through `BusinessAssistantEngine`.

Reused:
- `AiRequestUnderstandingService`
- `AiStructuredIntentParser`
- `AiIntentPlanValidator`
- `AiOperationExecutor`
- `AiToolExecutionService`
- `AiToolRegistry`
- Existing product, inventory, sales, purchase, customer, supplier, return, finance, report and audit tools
- Existing knowledge retrieval and citation validation
- Existing conversation persistence, run tracking, rate limiting, metrics and audit services

### New business question operations
- `SUPPLIER_COUNT` with authorized `SELECT COUNT(*) FROM suppliers`.
- `CUSTOMER_COUNT` with authorized `SELECT COUNT(*) FROM customers`.

The count methods count all rows. Active-only/deleted-row semantics must be agreed before changing the definition.

### Follow-up and planner improvements
- Structured parser prompt now derives the supported operation names from `AiOperation`.
- Parser receives recent conversation history.
- Parser can read start/end dates, filters, result limit, and a bounded secondary operation.
- New explicit questions supersede stale pending clarification slots.
- How-to questions are not mistaken for prohibited record mutations.
- Date range resolution supports today (including "to day"), yesterday, last 7/30 days, this/last week, this/last month, this/last calendar year, this/previous financial year.
- Defaults: Asia/Kolkata timezone and April financial-year start; both configurable.

## Important limitations

This is a lightweight runtime migration and a meaningful capability improvement, not a truthful claim that every conceivable ERP question is already implemented.

The current enum contains 67 operations. Source inspection found 64 explicit operation dispatch cases; `CLARIFICATION`, `KNOWLEDGE_QUERY`, and `UNSUPPORTED` are orchestration outcomes. Each dispatch still needs live database end-to-end verification.

Known capability gaps requiring schema and business-rule work:
- Active/inactive supplier/customer counts.
- Invoice counts grouped by status.
- Customer/supplier ledger statements and running balances.
- Receivables/payables ageing.
- Payment allocation/unallocated payments.
- Cash register movement history.
- Refund/return/supplier-credit reconciliation.
- Historical stock snapshots and inventory valuation.
- Additional product/category/brand/cashier analytics.
- Forecasts and what-if scenarios.
- General dependency-aware multi-tool plans beyond the bounded primary/secondary operation support.

Unsupported calculations such as profit, margin, COGS and historical valuation must not be guessed.

## Verification

Static checks performed:
- `pom.xml` parses as valid XML.
- No production Java source or test source references LangGraph4j or deleted graph classes.
- All 67 enum values were compared with the operation dispatcher; 64 have explicit dispatch cases and 3 are orchestration-only.
- Added tests for supplier/customer count classification, date range resolution, count response formatting and direct business-engine execution.
- Preserved the prompt-injection knowledge-tag sanitization test.

Maven compilation/tests were attempted with the project's Maven wrapper, but Maven 3.10.0 could not be downloaded from Maven Central in this environment. Therefore no successful compile/test result is claimed.

Run locally:
```powershell
.\mvnw.cmd -Dtest=ErpAiIntentClassifierTest,BusinessDateRangeResolverTest,BusinessResponseFormatterTest test
.\mvnw.cmd clean test
```

Then run live PostgreSQL checks with ADMIN, MANAGER and CASHIER accounts before deployment.
