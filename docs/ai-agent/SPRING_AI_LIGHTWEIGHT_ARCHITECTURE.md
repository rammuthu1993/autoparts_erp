# Lightweight Spring AI ERP Assistant

## Runtime flow

`AiAssistantController` -> `AiAssistantService` -> `BusinessAssistantEngine` ->
`AiRequestUnderstandingService` -> `AiIntentPlanValidator` -> `AiOperationExecutor` ->
`AiToolExecutionService` -> `AiToolRegistry` -> existing read-only ERP tools ->
`BusinessResponseFormatter` -> persisted assistant response.

Spring AI is used by `AiStructuredIntentParser` for structured intent fallback. Deterministic
classification remains the fast path. Conversation context is resolved by
`AiConversationContextService`; the parser receives the recent conversation history when
semantic planning is required.

## LangGraph removal

Removed:
- `langgraph4j-springai-agentexecutor` Maven dependency.
- `ErpAiAgentService` graph implementation.
- `ErpAiGraphWorkflow`.
- `ErpAiGraphState`.
- `ErpAiGraphNodes`.
- `ErpAiHybridIntentRouter`.

The live grounded-answer evaluation now calls `KnowledgeGroundedAnswerService` directly,
rather than invoking graph nodes.

## Added / changed

- `BusinessAssistantEngine`: direct, lightweight orchestration, timeout and cancellation.
- `BusinessResponseFormatter`: deterministic formatting of verified tool results.
- `BusinessDateRangeResolver`: shared relative date resolution using Asia/Kolkata by default
  and configurable financial-year start month.
- `SUPPLIER_COUNT` and `CUSTOMER_COUNT` operations, with authorized read-only SQL.
- Structured parser now lists supported `AiOperation` enum values and can parse date ranges,
  filters, limits and a secondary operation.
- `AiAssistantService` now invokes the lightweight engine.
- Supplier and customer count intent tests; date resolver and response formatter tests.

## Existing capabilities reused

The implementation reuses the current:
- `AiRequestUnderstandingService`
- `AiStructuredIntentParser`
- `AiIntentPlanValidator`
- `AiOperationExecutor`
- `AiToolExecutionService`
- `AiToolRegistry`
- Product, inventory, purchase, sales, customer, supplier, returns, financial, report and audit tools
- PostgreSQL FTS knowledge retrieval and citation validation
- Existing conversation, run persistence, rate limiting, metrics and audit services

## Important limitations / next work

This change establishes the lightweight runtime and connects the previously disconnected
structured-operation pipeline to the real chat endpoint. It does not make every conceivable
business question supported automatically.

The current operation catalogue has 67 enum values; 64 have explicit dispatch cases in
`AiToolExecutionService`. `CLARIFICATION`, `KNOWLEDGE_QUERY` and `UNSUPPORTED` are handled
as orchestration outcomes. Each operation still needs an end-to-end SQL and live-data test.

Some domain gaps remain, including supplier/customer count variants by active status,
payment allocations and cash movements, ledger statements, receivables/payables ageing,
and broad cross-domain analytics where no verified query method currently exists.

Multi-intent support executes a validated secondary operation sequentially when the planner
returns one. This is an initial bounded implementation, not a general arbitrary query planner.

## Configuration

- `app.business.timezone=Asia/Kolkata`
- `app.business.financial-year-start-month=4`
- `ai.agent.execution-timeout=60s`

## Verification

Maven execution could not be completed in the authoring environment because the wrapper
could not download Maven 3.10.0 from Maven Central. Run the commands in the README on a
machine with Maven available before deploying.
