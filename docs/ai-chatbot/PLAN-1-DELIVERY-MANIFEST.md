# Plan 1 fresh AI chatbot implementation — delivery manifest

Baseline archive: `autoparts-erp(20261129-142712).zip`

## Replacement performed
- Removed the previous `src/main/java/com/autoparts/erp/ai` implementation and recreated it.
- Removed the previous `src/test/java/com/autoparts/erp/ai` test package and created a new test package.
- New AI production source files: 26.
- New AI unit test classes: 6.
- Updated external tests that referenced removed legacy classes.
- Preserved existing Flyway migrations and database records.
- Preserved the shared exception-handler integration by reintroducing compatible exception types in the new package.

## New Plan 1 capabilities
- Spring AI ChatClient integration.
- Structured intent classification (`GENERAL`, `ERP_DATA`, `KNOWLEDGE`, `CLARIFICATION`).
- Deterministic Java orchestration.
- Conversation persistence on existing `ai_conversations` and `ai_messages`.
- Authenticated identity and authorities sourced from Spring Security.
- Conversation ownership enforcement.
- Recent-history loading and 12,000-character prompt budget.
- Per-user fixed-window request limiter.
- Per-conversation execution guard using lock striping.
- Safe sort-column allowlist and bounded pagination.
- Separate read-only AI datasource configuration.
- Compatible `/api/v1/ai` chat and conversation routes.

## New AI test package
- `src/test/java/com/autoparts/erp/ai/application/AiRequestRateLimiterTest.java`\n- `src/test/java/com/autoparts/erp/ai/application/ChatApplicationServiceTest.java`\n- `src/test/java/com/autoparts/erp/ai/application/ConversationExecutionGuardTest.java`\n- `src/test/java/com/autoparts/erp/ai/conversation/ConversationHistoryBudgetTest.java`\n- `src/test/java/com/autoparts/erp/ai/intelligence/IntentPlanTest.java`\n- `src/test/java/com/autoparts/erp/ai/security/AiUserContextFactoryTest.java`\n
## Existing test updates
- PostgreSQL conversation pagination integration test now targets `JdbcConversationRepository`.
- Datasource isolation test now verifies the new read-only datasource configuration.
- Production profile startup test no longer expects a Plan 2 product tool.
- Removed the obsolete AI pagination test from the general pagination test suite.
- Existing global exception handler tests continue to cover compatibility exception types.

## Explicit limitations — later plans
- No live ERP business tools in Plan 1.
- No PostgreSQL RAG retrieval/embeddings/citations in Plan 1.
- Cancellation route is retained but currently returns HTTP 409 because this synchronous Plan 1 request path does not run cancellable async jobs.
- Multi-intent execution, entity-reference resolution and conversation summarization are deferred.

## Verification
Static checks performed:
- POM parses as XML.
- No LangGraph4j, LangGraph, LangChain4j or legacy graph symbols in Java source/tests/POM.
- No references to removed legacy AI implementation symbols remain.
- AI package contains no brace-count mismatch.
- Existing non-AI references are limited to the shared exception handler and updated datasource/pagination integration tests.

Build status: **NOT VERIFIED**.
The environment provides Java 21 while the project requires Java 25. The Maven wrapper attempted to download Maven 3.10.0 but the distribution fetch failed. Run the commands below on a Java 25 machine before merging or deploying:

```powershell
java -version
.\mvnw.cmd clean test
```
