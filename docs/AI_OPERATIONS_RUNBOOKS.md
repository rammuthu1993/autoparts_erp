# Autoparts ERP AI Chatbot — Production Operations Runbooks

## 1. AI Provider Outage
- **Detection**:
  - `GET /actuator/health` or `GET /api/v1/ai/monitoring/overview` shows `aiProvider` / `providers.<name>.status = DOWN` or `DEGRADED`.
  - Operational alert `PROVIDER_DOWN_*` or `HIGH_AI_ERROR_RATE` fires.
  - Micrometer counters `ai.provider.errors.total` and `ai.provider.retries.total` spike.
- **Verification**:
  - Verify `SARVAM_API_KEY`, `spring.ai.openai.base-url`, and `app.ai.resilience.*` timeouts.
  - Check upstream provider status page without sending synthetic load.
- **Recovery**:
  - Application liveness (`/actuator/health/liveness`) remains `UP`; do not restart healthy pods unless configuration changed.
  - Once the upstream provider recovers, the next successful call resets `consecutiveFailures` to `0` and restores `UP`.

## 2. Database Outage / Pool Exhaustion
- **Detection**:
  - `/actuator/health/readiness` reports `DOWN` on `db`.
  - `GET /api/v1/ai/monitoring/overview` shows `system.threadsAwaitingDbConnection > 0` or `activeDbConnections == maxPoolSize`.
- **Verification**:
  - Check PostgreSQL connectivity and `spring.datasource.hikari.*` (`maximum-pool-size`, `connection-timeout`, `ai-tool-readonly-pool`).
  - Confirm `app.ai.datasource.username` (read-only AI role) is distinct from `spring.datasource.username`.
- **Recovery**:
  - Restore PostgreSQL connectivity or terminate stuck queries; HikariCP automatically recycles connections within `max-lifetime`.

## 2a. ERP AI Read Permission Errors
- **Detection**: The chat reply reports that a read-only ERP query could not be completed; server logs identify the `operation` and PostgreSQL permission error.
- **Verification**:
  - Confirm `app.ai.datasource.username` is the intended AI reader role and that its URL targets the same database/schema as the application datasource.
  - As a database administrator, apply `docs/sql/fix-ai-reader-product-master-grants.sql` to repair the restricted column grants, then connect as `autoparts_ai_reader` and run `docs/sql/verify-ai-tool-role.sql`.
  - Do not grant `SELECT ON ALL TABLES`, or switch ERP data reads to the application datasource to bypass the reader-role error.
- **Recovery**: Retry the failed question after correcting grants. Restart the application only if the AI datasource URL or credentials changed. If verification passes but a tool still fails, capture the operation and SQLState and compare its fixed query with the grant allowlist.

## 3. High Latency
- **Detection**:
  - `HIGH_AI_LATENCY` alert fires or `ai.execution.duration` / `ai.provider.duration` / `ai.rag.retrieval.duration` / `ai.tool.execution.duration` rises.
- **Verification**:
  - Inspect `GET /api/v1/ai/monitoring/overview` to isolate whether latency is in provider calls, RAG retrieval/reranking, or a specific ERP tool operation.
- **Mitigation**:
  - Tune `app.ai.resilience.provider-read-timeout`, `app.ai.rag.rerank-candidate-limit`, or `app.ai.memory.max-recent-messages` via environment variables.

## 4. High AI Cost / Token Consumption
- **Detection**:
  - `COST_BUDGET_WARNING` alert fires when `tokenUsage.estimatedCost` exceeds `app.ai.monitoring.budgets.daily-cost-warning-threshold`.
- **Verification**:
  - Review `tokenUsage.costByModel`, `estimatedUsageCount` vs `providerReportedUsageCount`, and `ai.tokens.input` / `ai.tokens.output`.
- **Mitigation**:
  - Lower `AI_NORMAL_MAX_OUTPUT_TOKENS`, `AI_BUDGET_MAX_TOKENS_PER_REQUEST`, or `AI_RATE_LIMIT_MAX_REQUESTS`, or update `app.ai.monitoring.pricing` versions.

## 5. RAG Ingestion Failure
- **Detection**:
  - `ai.rag.ingestion.total{status="failed"}` or `ai.rag.embedding.failures` increases, or `HIGH_EMPTY_RAG_RATE` alert fires.
- **Verification**:
  - Inspect `KnowledgeAdminController` (`GET /api/v1/ai/knowledge/documents`) for `FAILED` or unapproved documents and verify PDF/text size limits (`app.ai.rag.max-file-bytes`).
- **Recovery**:
  - Re-upload or re-index the corrected document after verifying embedding provider connectivity.

## 6. Application Restart & Rollback
- **Deployment / Restart**:
  - Graceful shutdown is enabled (`server.shutdown=graceful`, `spring.lifecycle.timeout-per-shutdown-phase=30s`), draining active requests and closing `aiExecutionExecutor`.
  - Verify `/actuator/health/liveness` and `/actuator/health/readiness` return `200 OK`, then run `POST /api/v1/ai/evaluation/run` (ADMIN) to confirm regression baselines.
- **Rollback**:
  - Redeploy previous artifact/container tag; Flyway migrations (`V54`–`V58`) are additive and backward-compatible with read queries.

## 7. Security Incident
- **Detection**:
  - `ELEVATED_SECURITY_EVENTS` alert or `GET /api/v1/ai/security/events` shows repeated `PROMPT_INJECTION_BLOCKED`, `TOOL_AUTHORIZATION_DENIED`, or `CONVERSATION_OWNERSHIP_DENIED` events.
- **Response**:
  - Preserve `ai_security_audit_events` and `audit_logs` records; correlate by `correlationId` and `subject`.
  - Revoke compromised JWTs/user sessions or rotate `SARVAM_API_KEY` / `FLYWAY_DB_PASSWORD` via environment secrets and restart.
