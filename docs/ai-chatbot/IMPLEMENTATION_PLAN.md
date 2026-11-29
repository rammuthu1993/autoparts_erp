# Autoparts ERP AI Chatbot — Fresh Replacement Implementation Plan

## 1. Objective

Replace the existing AI chatbot implementation inside `com.autoparts.erp.ai` with a clean, lightweight, production-oriented Spring AI module. Preserve the ERP application, business modules, authentication, authorization, and non-AI APIs.

The chatbot must handle natural-language ERP questions, multi-domain questions, follow-ups, comparisons, date ranges, summaries, and approved policy/SOP knowledge. It must never fabricate transactional facts or execute unrestricted SQL.

## 2. Baseline inspected

The uploaded project is a Spring Boot 4.1.1 application targeting Java 25. It uses PostgreSQL, Spring JDBC, Spring Security, Flyway, and Spring AI's OpenAI-compatible starter.

Business packages found:
- product
- inventory
- sales
- purchase
- customer
- supplier
- expense
- cashregister
- dailyclosing
- tax
- reports
- audit
- settings
- masters
- auth/security

The existing AI package contains 88 production Java source files and graph-based plus lightweight orchestration code. The project includes AI conversation, tool-audit, agent-run, and knowledge-document migrations. These schema objects and existing records must be reviewed before any schema change.

## 3. Target architecture

### Request path

Angular UI → `/api/v1/ai` controller → authenticated execution context → conversation service → deterministic Java orchestrator → validated plan → allowlisted ERP tools and/or knowledge retrieval → grounded response composer → persisted assistant response.

### Architectural components

1. **API layer**
   - Chat request/response DTOs
   - Conversation list, history, rename, archive and cancellation endpoints
   - Validation and stable error responses
   - Preserve existing API paths and response contracts where possible

2. **Security boundary**
   - Derive user identity and authorities only from Spring Security
   - Verify conversation ownership on every request
   - Apply role/permission checks to each tool
   - Never accept identity, roles, tenant or permission claims from the prompt or model
   - Keep ERP data access on a dedicated read-only datasource

3. **Conversation layer**
   - Persist user and assistant messages
   - Bounded recent-message history and compact conversation summary
   - Resolve references such as “that product”, “same supplier”, “last month” and “compare it”
   - Ask one focused clarification when entity, metric or period is ambiguous
   - Isolate concurrent runs per conversation and support cancellation

4. **Intent and planning layer**
   - Use Spring AI for language understanding and structured intent extraction
   - Use deterministic Java validation and routing
   - Support one or multiple intents in a single question
   - Resolve entities, metrics, filters, date ranges, grouping and comparison periods
   - Reject unknown operations, malformed parameters and unsupported mutations
   - Never allow the model to generate executable SQL

5. **ERP tool layer**
   - Typed Java tool contracts and explicit registry
   - One implementation per business capability
   - Parameterized SQL with fixed, reviewed query templates
   - Query timeout, row limit, pagination and bounded result payloads
   - Per-tool authorization and audit records
   - Read-only behavior by default

6. **Knowledge layer**
   - Ingest approved SOPs, manuals, policies, FAQs and guidelines
   - Preserve document approval lifecycle and role restrictions
   - Retrieve using PostgreSQL full-text search initially
   - Return document title, version and section citations
   - Never treat unapproved or unauthorized documents as answer evidence

7. **Response layer**
   - Separate transactional results from knowledge evidence
   - Use the LLM to explain verified results, not invent missing values
   - Support tables, ranked lists, period comparisons and concise summaries
   - State data gaps, unsupported metrics and permission restrictions clearly
   - Preserve source references for auditable answers

8. **Operations and resilience**
   - Provider timeouts and bounded retries
   - Per-user rate limits and token/context budgets
   - Concurrency controls and cancellation
   - Structured logs, metrics and tool execution audit
   - No secrets or sensitive raw data in logs

## 4. Business capability coverage

| Domain | Planned read capabilities |
|---|---|
| Products and masters | Product search, item/part number, brand, category, pricing and product comparisons |
| Inventory | Current stock, low/out-of-stock, stock valuation, movements and history |
| Sales | Sales totals, invoice details, customer/product/date/payment breakdowns and trends |
| Purchases | Purchase totals, invoice details, supplier breakdowns and pending payment views |
| Sales returns | Return history, returned items, refund status and return trends |
| Purchase returns | Supplier returns, credit notes and status |
| Customers | Customer lookup, purchase history, outstanding balance and customer ranking |
| Suppliers | Supplier lookup, purchase history and outstanding payable |
| Finance | Collections, receivables, payables and reconciled financial summaries |
| Expenses | Expense totals, categories, date trends and comparisons |
| Cash register | Session status, opening/closing values, cash differences and history |
| Daily closing | Closing status, reconciliation and variance summaries |
| Tax | GST/tax summaries and configuration lookup |
| Reports and analytics | Daily, weekly, monthly, yearly and custom-period analysis |
| Audit | Actor, action, timestamp and target record lookup |
| ERP knowledge | Approved policy, SOP, manual, guideline and FAQ answers |

The final query catalog must be mapped to actual source tables, columns, business rules and permission annotations. Unsupported metrics must be explicitly marked unsupported rather than approximated.

## 5. Phased implementation and exit criteria

### Phase 1 — Contract and schema audit
- Inventory current `/api/v1/ai` routes and frontend DTO expectations.
- Map every business domain to actual tables, columns, joins and existing report services.
- Inspect role/permission conventions and the AI read-only datasource.
- Document existing conversation and knowledge schema dependencies.
- Exit: approved integration map and no unknown destructive dependency.

### Phase 2 — Clean module replacement
- Remove old AI orchestration, graph classes, duplicated intent routers, execution pipelines and obsolete tests from the AI package.
- Preserve unrelated ERP code and shared security utilities.
- Preserve existing database records and immutable Flyway migration history.
- Exit: one new module structure and no LangGraph4j dependency or source references.

### Phase 3 — Foundation and API compatibility
- Implement DTOs, controller, conversation service, repository, ownership checks and error handling.
- Preserve current chat/history/list/rename/archive/cancel behavior.
- Add forward-only migrations only where required.
- Exit: API contract, persistence and security tests pass.

### Phase 4 — Conversation intelligence
- Implement context windowing, summaries, entity references and date-range resolution.
- Implement Spring AI structured intent extraction with deterministic validation.
- Support multi-intent plans and clarification state.
- Exit: follow-up, ambiguity, multi-turn and prompt-injection tests pass.

### Phase 5 — ERP tool platform
- Implement typed tool definitions, explicit registry and authorization.
- Implement parameterized read-only SQL and bounded execution.
- Add tool audit and safe result normalization.
- Exit: every registered tool has positive, negative, authorization, timeout and row-limit tests.

### Phase 6 — Domain coverage
- Implement domain tools in the capability table above, based on verified schema and business rules.
- Implement multi-domain composition and safe aggregation.
- Exit: a documented question suite passes for every supported domain and cross-domain combination.

### Phase 7 — Knowledge assistant
- Implement document ingestion, approval-aware retrieval, role filtering and citations.
- Exit: retrieval tests verify document version, approval, role access and citation correctness.

### Phase 8 — Grounded response generation
- Implement structured evidence packaging and response generation.
- Distinguish data facts, derived calculations, knowledge evidence and general guidance.
- Exit: hallucination/grounding tests demonstrate that absent evidence is not invented.

### Phase 9 — Production hardening
- Add timeout, retry, cancellation, concurrency, rate limit, token budget, metrics and operational controls.
- Exit: resilience, load-boundary and security tests pass.

### Phase 10 — Verification and delivery
- Run full Maven clean compile and test under Java 25.
- Run static scan for LangGraph4j dependencies/imports/symbols.
- Run API integration tests and migration validation.
- Provide complete source ZIP, architecture documentation, tool catalog, test report and known limitations.
- Exit: build and tests are verified; no claim of success is made without logs.

## 6. Non-negotiable engineering rules

- No LangGraph4j or alternative graph-agent framework.
- No arbitrary model-generated SQL.
- No direct model access to unrestricted repositories or datasource.
- No writes, payments, invoice posting, stock adjustments, cash opening/closing or deletes through chat in this read-only release.
- No cross-user conversation or memory leakage.
- No use of unapproved or role-inaccessible knowledge documents.
- No invented totals, balances, stock, dates, statuses, margins or profit.
- No editing already-applied Flyway migrations.
- No deletion of existing conversation/knowledge records as part of code replacement.
- No claiming build/test success until the complete project has actually compiled and tests have run.

## 7. Verification commands

Run from the backend project root using Java 25:

```powershell
java -version
.\mvnw.cmd clean compile
.\mvnw.cmd test
```

Also run the project-specific LangGraph4j scan and API integration suite.

## 8. Delivery expectations

The delivery should include:
- Full backend project ZIP with the replacement chatbot source
- Architecture and setup documentation
- Supported-question and tool catalog
- Database migration notes
- Test results and exact build environment
- Explicit list of any unsupported or schema-blocked capabilities
