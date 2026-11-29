# AI chatbot replacement — implementation status

## Scope and preservation

The new runtime is being introduced as a replacement for the previous graph/legacy orchestration path. The existing ERP modules, `/api/v1/ai` controller contract, conversation repository and Flyway migration history are preserved. Existing conversation and knowledge records are not deleted.

## Implemented in this increment

- Removed the LangGraph4j agent, graph state, graph nodes and graph workflow source files.
- Removed the old graph-driven and overlapping intent/execution orchestration classes.
- Removed the old graph evaluation controller/service and graph-coupled tests.
- Routed `AiAssistantService` through the new deterministic `AiChatOrchestrator`.
- Added structured untrusted intent-plan and tool-call contracts.
- Added an explicit server-side read-tool registry. The model can select only registered capabilities.
- Added a new product read tool for product search, active product count and low-stock lookup.
- Added normalized ERP tool evidence and tool execution auditing.
- Added a new PostgreSQL full-text RAG retriever with approved-document, active-document, effective-date and role filtering.
- Added grounded answer composition, untrusted-evidence handling and deterministic source listing.
- Added initial tests for tool allowlisting, product-tool authorization and RAG retrieval query policy.

## Remaining implementation work

- Complete the new ERP tool catalog for inventory, sales, purchases, returns, customers, suppliers, finance, expenses, cash sessions, daily closing, tax, reports and audit. Product is the only new native runtime tool in this increment.
- Replace the remaining old domain tool classes with new `AiReadTool` implementations.
- Rebuild conversation memory, entity resolution, date interpretation, clarification and multi-intent validation in the new runtime.
- Rebuild citation validation, ingestion lifecycle tests and RAG evaluation for the new retriever.
- Rebuild the deleted security, concurrency, domain coverage and end-to-end tests against the new architecture.
- Complete cancellation semantics, bounded provider retry/timeout handling and per-user concurrency controls.
- Remove obsolete AI model/enums/DTOs and remaining unused service/tool classes after replacement coverage is in place.
- Run the full Maven build and integration suite using Java 25.

## Safety invariants

- No arbitrary model-generated SQL.
- No write-capable ERP operation is exposed as a chat tool.
- Tool execution requires trusted server-side identity and permissions.
- ERP lookups use the dedicated AI read-only datasource.
- RAG returns only approved, active, effective and role-authorized document chunks.
- Flyway migration history and existing conversation/knowledge records are preserved.

## Verification status

Static source scan found no LangGraph4j imports, dependency declarations, or graph symbols in the current Java source/tests and `pom.xml` at this increment. Full compilation/tests have not been run: the available runtime has Java 21, while this project requires Java 25, and the Maven wrapper distribution is not locally available. Do not treat this increment as production-ready until the remaining work and Java 25 build are complete.
