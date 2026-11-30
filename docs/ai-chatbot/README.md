# Auto Parts ERP AI Chatbot — Lightweight Spring AI

## Runtime architecture

The chatbot uses a deterministic Java orchestration pipeline. LangGraph4j and graph-state execution are not part of this module.

```text
AiAssistantController
  -> AiAssistantService
      -> BusinessAssistantEngine
          -> AiRequestUnderstandingService
              -> ErpAiIntentClassifier (deterministic first)
              -> AiStructuredIntentParser (Spring AI fallback)
              -> AiConversationContextService
              -> ErpAiPendingClarificationStore
              -> AiIntentPlanValidator
          -> AiOperationExecutor
              -> AiToolExecutionService
                  -> AiToolRegistry
                      -> Product / Inventory / Sales / Purchase /
                         Customer / Supplier / Return / Finance /
                         Reports / Audit tools
          -> BusinessResponseFormatter

Knowledge questions:
BusinessAssistantEngine -> KnowledgeGroundedAnswerService
  -> authorized retrieval -> grounded generation -> citation validation
```

## Supported business areas

- Products: search, count, details, stock, available quantity, minimum stock, low stock, comparison.
- Inventory: movement history, movement summary, date-range movements, recent movements, adjustments.
- Customers: count, search, details, sales history, outstanding balance.
- Suppliers: count, search, details, purchase history, purchase summary.
- Sales: search, details, date-range sales, sales by customer, summary, status.
- Purchases: search, details, date-range purchases, supplier purchases, summary, status.
- Returns: sales-return and purchase-return search/details, return summary.
- Finance: cash-register status, expense summaries/categories, daily closing, cash discrepancies.
- Reports: KPI summary, inventory ABC/XYZ, customer RFM, reconciliation discrepancies, COGS/profit explanation.
- Audit: audit log search and AI tool-run history.
- ERP knowledge: authorized policy/SOP/document retrieval with citation validation.

The tool executor is the source of truth for transactional facts. The LLM may help interpret ambiguous natural-language requests, but it does not generate SQL and does not invent ERP records or numeric values.

## Security and safety

- The controller derives the user identity and authorities from Spring Security.
- The execution context is checked before tool execution.
- Each domain tool enforces its own authorization rules and read-only SQL policy.
- Tool calls are audited and measured.
- Per-user request limits and a global concurrency limit are enforced.
- Write operations (create/update/delete/post/payment/stock adjustment/session open or close) are not exposed through this read-only assistant.
- Knowledge retrieval must enforce document-level authorization and citations are validated before returning grounded answers.

## Follow-up behavior

Conversation history is passed to request understanding. Product entity follow-ups are resolved from prior messages; pending clarifications are scoped to the conversation and authenticated user. If a reference is ambiguous, the assistant asks for clarification rather than guessing.

## Build

Use the JDK version configured by the project (`java.version=25`) and the Maven wrapper:

```powershell
.\mvnw.cmd clean compile
.\mvnw.cmd test
```

The project ZIP is source-only; generated `target` and historical Surefire artifacts are intentionally excluded.


## Plan 3 — approved-document knowledge assistant

See [Plan 3 implementation](PLAN-3-POSTGRES-RAG.md) and [delivery report](PLAN-3-DELIVERY-REPORT.md) for document ingestion, human approval, PostgreSQL full-text retrieval, role filtering, and citations.
