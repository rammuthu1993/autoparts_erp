> **Superseded on 2026-11-29:** The runtime architecture in this document described the former LangGraph4j implementation. The current implementation is documented in `SPRING_AI_LIGHTWEIGHT_ARCHITECTURE.md` and `BUSINESS_QUESTION_COVERAGE_STATUS.md`.

# Auto Parts ERP AI Assistant: Five-Stage Implementation Plan

This document outlines the detailed roadmap for evolving the Auto Parts ERP AI agent into a production-grade, secure, and observable ERP assistant using LangGraph4j 1.9.7 and Spring AI 2.0.2.

---

## Strategic Principles & Constraints

1. **Orchestration**: LangGraph4j 1.9.7 remains the central orchestration framework.
2. **Transactional Truth**: All business-critical ERP facts (stock, prices, purchases, sales, debts, expenses) are retrieved through live parameterized Spring JDBC queries.
3. **Database Schema Verification**: All proposed database tables, columns, joins, repositories, and financial calculations must be verified against the actual PostgreSQL schema and existing repositories before implementing any domain tool. The coverage matrix defines architectural targets, not proof of existing schema.
4. **Knowledge Retrieval (RAG)**: RAG is strictly reserved for unstructured business documents (manuals, warranty policies, standard operating procedures). Transactional queries never query vector stores.
5. **Backend Security & Asynchronous Context**: Role-based access control is enforced in Java tool methods (`ROLE_ADMIN`, `ROLE_MANAGER`, `ROLE_CASHIER`), independent of LLM prompts. Because LangGraph4j executes asynchronously across worker threads, default `SecurityContextHolder` thread-local context is lost. To ensure fail-closed security, authenticated identity and authorities are extracted on the HTTP request thread in `AiAssistantController` / `AiAssistantService` into an immutable, server-controlled `ErpAiExecutionContext` (defensive copy via `Set.copyOf()`), passed through a trusted server-side invocation path to protected tools. Protected tools validate authorization before JDBC query execution. Graph state may carry workflow data, but is never the authorization authority. Under no circumstances may roles or permissions be accepted or derived from user prompts or LLM output.
6. **Strict Read-Only Policy**: Stage 2 tools are strictly read-only. Unintended mutations ("create purchase", "adjust stock") are deterministically rejected.
7. **Flyway Migration Isolation & Pre-Production Dependency**: Flyway migrations V29 and V30 (`ai_agent_runs`) are left untouched during development. No V31 or clean/repair operations will run now. However, production migration reconciliation for `ai_agent_runs` is a mandatory blocking dependency that must be resolved prior to deploying the complete application and V32 RAG migration to a fresh production database.
8. **Stage-by-Stage Control**: Work is executed strictly one stage at a time with explicit user review and approval between stages.

---

## Provisional Target SLAs (Subject to Representative Load Measurement)

> [!NOTE]
> All SLA targets defined below are **provisional targets**. Production SLA compliance cannot and will not be claimed until the assistant is benchmarked under representative load in Stage 5. Measurements must be tracked separately across three distinct latency tiers:
> 1. **Database / Tool Query Latency**: Time spent executing parameterized JDBC queries against PostgreSQL.
> 2. **LLM Provider Latency**: Time spent in external network inference calls to the AI model provider.
> 3. **End-to-End Chat Latency**: Total wall-clock time from incoming HTTP request to final validated response.

| Metric | Provisional Target SLA | Measurement Method |
| :--- | :--- | :--- |
| **Database / Tool Query Latency (p95)** | < 1,500 ms | Separate Micrometer `ai.tool.duration` timer |
| **LLM Provider Latency (p95)** | < 2,500 ms | Separate Micrometer `ai.provider.duration` timer |
| **End-to-End Chat Latency (p95)** | < 4,000 ms | Separate Micrometer `ai.request.duration` timer |
| **Intent Classification Accuracy** | > 95% on evaluation dataset | Automated assertions in `ErpAiDomainEvaluationTest` |
| **Authorization Leak Rate** | **0.0%** (Zero Tolerance) | Automated adversarial role tests (sync & async) |
| **SQL Injection Vulnerability** | **0.0%** (Zero Tolerance) | Parameterized JDBC assertion verification |
| **Concurrent Execution Capacity** | 10 concurrent active graph runs | Load benchmark with HikariCP pool monitoring |
| **Token Budget Compliance** | < 2,500 tokens per request | `ChatResponse.getMetadata().getUsage()` tracking |

---

## Detailed Stage Roadmaps

### STAGE 1: Documentation Baseline, State Schema Design & Traceability Setup
* **Objective**: Establish the persistent documentation framework in `docs/ai-agent/`, verify the LangGraph4j 1.9.7 channel API signatures, document the multi-domain Business Question Coverage Matrix, record the deferred migration notice, and establish the Maven test baseline.
* **Scope**: Documentation and baseline inspection ONLY. Zero source code, schema, or migration changes.
* **Implementation Tasks**:
  1. Author `docs/ai-agent/ARCHITECTURE.md` with verified `Channels.base()` signatures.
  2. Author `docs/ai-agent/BUSINESS_QUESTION_COVERAGE.md` covering all 10 ERP domains with mandatory database verification notice.
  3. Author `docs/ai-agent/IMPLEMENTATION_PLAN.md` with provisional SLA targets and distinct latency tiers.
  4. Author `docs/ai-agent/IMPLEMENTATION_STATUS.md` recording task status, test baseline, and deferred tasks.
  5. Inspect and document actual Maven test baseline: **185 total tests across 13 suites: 184 passed, zero failures, one PostgreSQL authentication error** in `PostgresQueryTimeoutIntegrationTest` (environment configuration issue). (The test suite is preserved with this exact baseline and not described as completely passing).
* **Deliverables**: Five markdown documents in `docs/ai-agent/` (including `STAGE_2A_VERIFIED_IMPLEMENTATION_MAP.md`).
* **Complexity**: Low.

---

### STAGE 2: ERP Business Intelligence and Dynamic Read-Only Tool Coverage
* **Objective**: Build modular, read-only Spring JDBC domain tools across all ERP modules, implement hybrid intent classification (deterministic fast-path + structured LLM classification fallback), multi-entity context resolution, typed LangGraph4j state channels, and role-based tool authorization.
* **Read-Only Scope**: Tools only read ERP data. Mutation requests ("create purchase", "adjust stock", "record payment") are rejected with a helpful explanation.
* **Sub-Staged Approval Gates**: To minimize blast radius across ERP modules, Stage 2 is partitioned into five distinct sub-stages:

#### STAGE 2A: Read-Only Code & Schema Audit (Verified Implementation Map) [COMPLETED]
* **Scope**: Read-only inspection of live database schema (`V1`–`V30`), existing service interfaces, repositories, and current AI tools. **Zero code, schema, or migration changes.**
* **Deliverable**: `docs/ai-agent/STAGE_2A_VERIFIED_IMPLEMENTATION_MAP.md` documenting verified column names, foreign keys, calculation formulas, existing AI hooks, and the immutable execution context safeguard.

#### STAGE 2B: Product & Inventory Tools, Typed State, and Immutable Security Context [AWAITING USER APPROVAL]
* **Scope**: Foundational security, defensive immutability, typed channels, and core catalog/inventory tools.
* **Core Architectural Principles for Stage 2B**:
  1. *Never Authorize from Graph State Alone*: Every protected tool method receives `ErpAiExecutionContext` through a server-controlled invocation path, independent of mutable graph state or LLM output.
  2. *Authorize Before JDBC Execution*: Authorization checks execute before opening JDBC statements; tests must assert zero database interactions on unauthorized requests.
  3. *Test Asynchronous Security Isolation*: Concurrently execute requests from different users with different roles (e.g. Cashier vs Manager); verify zero cross-execution security context leakage.
  4. *Preserve Existing Behavior*: Existing test suites for `ProductLookupTool` and `InventoryHistoryLookupTool` must continue passing after integration.
  5. *Careful Dead Code Removal*: Before deleting `AiToolRegistry.java`, verify zero usages across Spring configurations, properties, tests, reflection, and dependency injection.
  6. *Operation-Specific Permissions*: Keep permissions granular (Product search and current stock require `@SalesAccess`; inventory movement history and adjustments require `@AdminOrManager`).
* **Implementation Tasks**:
  1. Create `com.autoparts.erp.ai.security.ErpAiExecutionContext` with `Set.copyOf()` defensive immutability, non-null `conversationId`, and validated roles.
  2. Create `com.autoparts.erp.ai.security.ToolAuthorizationException` (typed security exception).
  3. Extract `authentication.getAuthorities()` in `AiAssistantController` / `AiAssistantService` on the HTTP thread and instantiate `ErpAiExecutionContext`.
  4. Implement typed channels in `ErpAiGraphState.java` using verified `Channels.base(...)` signatures.
  5. Refactor `ProductLookupTool` and `InventoryHistoryLookupTool` to validate `ErpAiExecutionContext` prior to JDBC queries.
  6. Add low-stock query tool (`getLowStockProducts()`) in inventory tools with `@SalesAccess` validation.
  7. Safely remove unreferenced prototype `AiToolRegistry.java`.
  8. Implement asynchronous security isolation tests and unit tests.
* **Deliverable**: Core tools, typed state, immutable security context, unit and async security tests.

#### STAGE 2C: Purchase, Sales, Customer, and Supplier Tools [QUEUED]
* **Scope**: Commercial ERP domain tools.
* **Implementation Tasks**:
  1. Implement `PurchaseAiTools.java` (`getPurchaseByNumber`, `getPurchasesBySupplier`, `getPurchasesByDateRange`, `getLastPurchasePrice`). Requires `@AdminOrManager`.
  2. Implement `SalesAiTools.java` (`getSaleByInvoiceNumber`, `getSalesByCustomer`, `getSalesSummaryByDateRange`). Requires `@SalesAccess`.
  3. Implement `CustomerAiTools.java` (`searchCustomers`, `getCustomerDetails`, `getCustomerOutstandingBalance`). Requires `@SalesAccess`.
  4. Implement `SupplierAiTools.java` (`searchSuppliers`, `getSupplierDetails`, `getSupplierPayablesSummary`). Requires `@SalesAccess` for contact, `@AdminOrManager` for debts.
* **Deliverable**: Commercial domain tool beans and unit tests.

#### STAGE 2D: Returns, Financial, and Reports Tools [QUEUED]
* **Scope**: Operations, financials, ledgers, and reporting.
* **Implementation Tasks**:
  1. Implement `ReturnAiTools.java` (sales returns, refunds, purchase returns, supplier credits).
  2. Implement `FinancialAiTools.java` (open cash register sessions, expenses by date, daily closings).
  3. Implement `ReportAiTools.java` (KPI summaries, ABC/XYZ inventory metrics, RFM customer cohorts, reconciliation discrepancies; enforces system limitation that transaction-level historical COGS and gross profit are unavailable).
  4. Instrument all tools with audit logging to `ai_tool_runs`.
* **Deliverable**: Operational & financial tool beans, audit logger, and unit tests.

#### STAGE 2E: Hybrid Routing, Multi-Entity Context, and Dynamic Synthesis [QUEUED]
* **Scope**: Intent classification, context resolution, and graph orchestration.
* **Implementation Tasks**:
  1. Upgrade `ErpAiIntentClassifier.java` for multi-domain queries and entity extraction.
  2. Upgrade `ErpAiConversationContextResolver.java` for multi-entity context resolution (Products, Invoices, Purchases, Customers, Suppliers).
  3. Refactor `ErpAiGraphNodes.java` to dynamically dispatch across all domain tools.
  4. Update `erp-system-prompt.st` with full ERP domain descriptions and injection delimiters.
  5. Execute full Stage 2 regression and evaluation test suite.
* **Deliverable**: Dynamic graph pipeline, context resolver, and comprehensive integration test suite.

---

### STAGE 3: Advanced AI Capabilities and Grounded Knowledge RAG
* **Objective**: Implement an enterprise RAG pipeline for unstructured business documentation (SOPs, warranty policies, return guidelines) using an abstracted retrieval engine architecture (PostgreSQL Full-Text Search primary, pgvector optional extension), server-side role-based pre-filtering, and source citations.
* **Sub-Staged Approval Gates**: Partitioned into Stage 3A (Feasibility & Architecture Audit) and Stage 3B (Schema, Ingestion & Retrieval Implementation).

#### STAGE 3A: RAG Feasibility and Architecture Audit [COMPLETED]
* **Scope**: Technical audit and architectural design across embedding providers, PostgreSQL 18 environment, FTS fallback, schema DDL, access control, ingestion, LangGraph4j routing, and migration safety. **Zero code, schema, or migration changes.**
* **Key Audit Findings**:
  1. *Host PostgreSQL 18*: `vector` (pgvector) C extension is not present in the inspected host installation (`C:\Program Files\PostgreSQL\18\share\extension`).
  2. *Embedding Provider*: Sarvam AI offers `embeddinggemma-2` (768 dimensions) via `POST https://api.sarvam.ai/v2/embeddings`. However, Spring AI 2.0.2 with `base-url=https://api.sarvam.ai/v1` appends `/embeddings`, creating a path mismatch, and Sarvam requires Provisioned Throughput tier access.
  3. *Primary Production Engine (Lexical RAG)*: PostgreSQL native Full-Text Search (`tsvector` + GIN + `ts_rank_cd(..., 5)` combining flag 1 length normalization with flag 4 extent distance) is designated as the primary production engine for lexical retrieval. Latency is an unmeasured target (target < 50ms) requiring Stage 5 representative load benchmarks. Semantic/hybrid retrieval is preserved as a future enhancement.
  4. *Security & Pre-Filtering*: Strict server-side pre-filtering in SQL `WHERE d.required_role IN (...)` using immutable `ErpAiExecutionContext.authorities()`.
  5. *Double Active & Version Safety*: Both `knowledge_chunks.active = TRUE AND knowledge_documents.active = TRUE` enforced in retrieval query. Partial unique index `uq_knowledge_documents_single_active_version` guarantees at most one active version per document code at the database level.
  6. *Spring AI 2.0.2 pgvector Behavior*: `initialize-schema` is disabled by default; if enabled, it executes `CREATE EXTENSION` and fails startup if the extension files are missing.
  7. *Flyway Safety*: V29/V30 collision remains deferred under DEC-001/DEF-001. V32 is reserved for Stage 3B.
* **Deliverable**: `docs/ai-agent/STAGE_3A_RAG_FEASIBILITY_AUDIT.md`.

#### STAGE 3B: FTS-Based Lexical RAG Implementation [COMPLETED]
* **Scope**: Implementation of knowledge schema, ingestion service, lexical retrieval engine, LangGraph4j node integration, and comprehensive test suite.
* **Implementation Tasks**:
  1. Create migration `V32__create_knowledge_tables.sql` (`knowledge_documents` and `knowledge_chunks` with `chunk_vector TSVECTOR GENERATED ALWAYS AS ... STORED`, partial unique index `uq_knowledge_documents_single_active_version`, JSONB metadata, `required_role`, version).
  2. Implement `KnowledgeIngestionService` using Apache PDFBox 3.x for PDF, standard Java for TXT/Markdown (500-token chunks with 50-token overlap as initial experimental parameters, word-based token estimator labeled as approximate, SHA-256 deduplication, magic byte checks, transactional boundaries with advisory locking).
  3. Implement `KnowledgeRetrievalEngine` abstraction with `PostgresFtsRetrievalEngine` (primary lexical engine using `ts_rank_cd(..., 5)` combining flag 1 length normalization with flag 4 extent distance).
  4. Implement `KnowledgeRetrievalService` with SQL inner-join pre-filtering against `knowledge_documents.active = TRUE`, `knowledge_chunks.active = TRUE`, and `ErpAiExecutionContext.authorities()`.
  5. Integrate `retrieve_knowledge -> validate_retrieved_context -> generate_grounded_response -> validate_citations` nodes into LangGraph4j workflow for `KNOWLEDGE` intent.
  6. Format grounded answers with mandatory Markdown citations (`[Source: <Title> v<Version>, §<Section>]`), prompt injection delimiter sanitization, and deterministic zero-document fail-safe.
  7. Develop and execute comprehensive test suite (70 Stage 3B tests across 9 test classes, full suite 403 tests passing across 38 classes, 0 failures, 0 skipped; live PostgreSQL 18.4 verification & test-harness safety complete).
* **Deliverable**: `docs/ai-agent/STAGE_3B_RAG_IMPLEMENTATION.md`.

#### STAGE 3C: Retrieval Evaluation and Improvements [IN PROGRESS — Phases 1, 2 & 3 Completed; Phase 4 Queued]
* **Scope**: Establish representative evaluation corpus, evaluate chunking parameters against realistic documents, benchmark FTS lexical retrieval quality, optimize query formulation, and verify grounded answers.
* **Phase 1 Tasks (Completed)**:
  1. Author four deterministic synthetic fixtures under `src/test/resources/knowledge/`: `POL-WAR-001.md`, `SOP-CSH-001.txt`, `POL-RET-001.pdf`, and `FAQ-GST-001.md` with explicit synthetic test fixture disclaimers.
  2. Implement `GeneratePdfCorpusFixture` for multi-page PDF generation via Apache PDFBox 3.x.
  3. Implement `KnowledgeEvaluationCorpusTest` with 7 focused tests validating parser compatibility, PDF reading order across pages, Markdown heading hierarchy, plain-text boundaries, and ingestion contracts.
  4. Perform test-harness safety review and reachability probe corrections in `PostgresFtsRetrievalIntegrationTest`.
* **Deliverable**: `docs/ai-agent/STAGE_3C_PHASE_1_CORPUS.md`.
* **Phase 2 Tasks (Completed)**:
  1. Implement automated empirical benchmark suite `ChunkingBenchmarkTest.java` evaluating `DocumentChunker(500, 50)` against all four corpus fixtures.
  2. Measure chunk distribution, token estimation ratios (aggregate ratio 3.99 chars/estimated-token; 26,611 chars / 6,667 tokens = 3.9915), sentence boundary preservation (81.8%), paragraph preservation (100%), and word boundary integrity (100%).
  3. Analyze sizing anomalies (0 oversized, 8 undersized [24.2%] caused by parent header stubs) and overlap mechanics across formats.
  4. Formulate recommendations for anti-stub header aggregation and plain-text/PDF heading detection for Phase 3+.
* **Deliverable**: `docs/ai-agent/STAGE_3C_PHASE_2_CHUNKING_BENCHMARK.md`.
* **Phase 3 Tasks (Completed)**:
  1. Author 28-case evaluation dataset `retrieval-evaluation-dataset.json` across 6 categories (Direct Keyword, Natural Language, Term Variation, Multi-Term, Negative Out-of-Scope, Role-Restricted).
  2. Implement `KnowledgeRetrievalEvaluationTest.java` (28 tests: 12 unit tests + 16 live integration tests) evaluating precision, recall, hit rate, and MRR against live PostgreSQL 18.4 with run-specific document isolation (`EVAL_<type>_<uuid>`), UUID-based cleanup, fail-closed role-isolation verification, and undefined ($0/0$) negative-query metrics recorded as `Double.NaN` (`N/A`).
  3. Measure baseline metrics on unmodified `PostgresFtsRetrievalEngine`: Document Hit Rate 78.3% (18/23), Section Hit Rate 69.6% (16/23), MRR 0.6232, 100% Negative Query Rejection (5/5), 0 Role Isolation Violations, and 0.81 ms average retrieval latency (Min: 0.42 ms, Max: 1.63 ms).
  4. Document genuine lexical FTS limitations: Boolean `AND` conjunction in `websearch_to_tsquery`, conversational filler dropoff, synonym mismatch, cross-chunk term scatter, and absence of secondary deterministic tie-breaker.
  5. Execute and reconcile full 11-class RAG regression suite: 108 tests run, 108 passed, 0 failures, 0 errors, 0 skipped.
* **Deliverable**: `docs/ai-agent/STAGE_3C_PHASE_3_RETRIEVAL_EVALUATION.md`.
* **Phase 4 Tasks (Queued — Awaiting Approval)**:
  1. Query preprocessing, stopword expansion, and conversational filler stripping.
  2. Multi-tier retrieval fallback (exact phrase -> Boolean `AND` -> weighted `OR` disjunction).
  3. Deterministic secondary sorting (`ORDER BY relevance_score DESC, c.chunk_index ASC, c.id ASC`).
  4. Re-benchmarking against the Phase 3 baseline dataset.

---

### STAGE 4: Production Reliability, Security and Observability
* **Objective**: Harden the assistant for high availability and observability by implementing a bounded provider retry policy with backoff and jitter, rate limiting, structured audit logging in `ai_tool_runs`, and Micrometer metrics.
* **Implementation Tasks**:
  1. Inspect and reuse existing concurrency (`ActiveExecution`, `ConcurrentHashMap`) and cancellation mechanisms in `ErpAiAgentService`.
  2. Implement `AiResilienceService`:
     * Max 3 retry attempts for transient errors (HTTP 429, 502, 503, 504, connection reset).
     * Exponential backoff (1s, 2s, 4s) with +/- 25% random jitter.
     * Respect `Retry-After` header.
     * Never retry client validation (400), authentication (401), or authorization (403) errors.
     * Bounded by overall `ai.agent.execution-timeout=60s`.
  3. Implement `AiRateLimiterService`:
     * Sliding window rate limiter (20 requests/minute per authenticated user).
     * Global active execution limit (max 10 concurrent runs) to protect HikariCP connection pool.
     * Returns HTTP 429 with `Retry-After` header.
  4. Instrument LangGraph4j nodes and tool executions with Micrometer (`ai.request.duration`, `ai.node.duration`, `ai.tool.duration`, `ai.token.usage`).
  5. Persist every tool execution to `ai_tool_runs` with parameter JSON, execution duration, row counts, and status.
  6. Implement conversation history token budgeting (2,000-token window) to prevent LLM context exhaustion.
* **Deliverables**: Resilience service, rate limiter, audit logging, and Actuator metrics.
* **Complexity**: Medium.

---

### STAGE 5: Testing, Evaluation, and Production Readiness
* **Objective**: Construct a central evaluation dataset with 150+ business scenarios, execute comprehensive regression, security, and load tests across all ERP domains, benchmark provisional SLAs under representative load, and produce the final production readiness evaluation report.
* **Implementation Tasks**:
  1. Build evaluation dataset in `ErpAiDomainEvaluationTest`:
     * Direct questions across all 10 domains.
     * Natural language variations, misspellings, colloquial terms.
     * Relative date interpretation ("last month", "yesterday", "Q3").
     * Multi-condition queries (supplier + date + status).
     * Multi-intent queries (stock + last purchase price).
     * Disambiguation and clarification prompts.
     * Empty result handling.
  2. Implement adversarial tests in `ErpAiSecurityAuthorizationTest`:
     * Cross-user conversation access prevention.
     * Role-based tool access enforcement (Cashier blocked from supplier costs and daily closing).
     * Asynchronous authorization tests across worker thread pools.
     * Prompt injection attacks (jailbreaks, SQL injection strings, secret leakage).
  3. Implement concurrency load tests in `ErpAiConcurrencyLoadTest`.
  4. Benchmark provisional SLAs under representative multi-user concurrent load:
     * Measure separate database/tool latency, LLM provider latency, and end-to-end latency.
     * Verify compliance before claiming production readiness.
  5. Execute full Maven test suite using deterministic mocked LLM responses.
  6. Compile benchmark metrics into `docs/ai-agent/EVALUATION_REPORT.md`.
  7. Finalize production deployment checklist and update `IMPLEMENTATION_STATUS.md`.
* **Deliverables**: Comprehensive test suite, evaluation report, and production sign-off.
* **Complexity**: Medium.

---

## Stage Dependency Matrix

| Stage | Prerequisites | Output Delivered | Verification Milestone |
| :--- | :--- | :--- | :--- |
| **Stage 1** | None | Architecture, matrix, plan, and status docs | Document baseline committed; zero code modifications |
| **Stage 2A** | Approved Stage 1 | Verified Implementation Map & Architecture Safeguard | Audit complete; verified against schema `V1`–`V30`; zero code modifications |
| **Stage 2B** | Approved Stage 2A | Product & Inventory tools, typed state, immutable security context | Unit tests pass; async security authorization verified |
| **Stage 2C** | Approved Stage 2B | Purchase, Sales, Customer, and Supplier tools | Commercial ERP query & role tests pass |
| **Stage 2D** | Approved Stage 2C | Returns, Financial, and Reports tools + audit logging | Operational & financial query tests pass |
| **Stage 2E** | Approved Stage 2D | Multi-domain classifier, context resolver, graph routing | End-to-end regression tests pass; Stage 2 complete |
| **Stage 3A** | Approved Stage 2E | RAG feasibility and architecture audit | Comprehensive audit document delivered; zero code/schema modifications |
| **Stage 3B** | Approved Stage 3A<br>*(Dependency Note: Flyway reconciliation for V29/V30 must occur before fresh production DB deploy)* | FTS-based lexical RAG pipeline, V32 schema, access-controlled retrieval, strict citations, injection defense, test safety | COMPLETED & VERIFIED: 403 tests run, 403 passed, 0 skipped, 0 failures across 38 suites (PostgreSQL 18.4 live integration & safety guards verified) |
| **Stage 3C** | Approved Stage 3B | Retrieval evaluation, synthetic corpus, chunking & ranking benchmarks | IN PROGRESS: Phases 1, 2 and 3 completed (108 RAG regression tests passing across 11 classes, 448 passing tests across 41 suites; baseline metrics: 78.3% DocHit, 69.6% SecHit, 0.6232 MRR, 100% Negative Rejection, 0 Role Violations, 0.81 ms latency); Phase 4 queued and awaiting user approval |
| **Stage 4** | Approved Stage 3 | Transient retry, rate limiter, `ai_tool_runs` audit, metrics | Fault injection tests pass; audit rows verified; metrics exposed |
| **Stage 5** | Approved Stages 1-4 | 150+ evaluation tests, load tests, sign-off report | Test suites pass; provisional SLAs verified under representative load; production ready |
