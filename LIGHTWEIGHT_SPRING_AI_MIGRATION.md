# Lightweight Spring AI migration (2026-11-29)

The active ERP assistant runtime is:

`AiAssistantService -> BusinessAssistantEngine -> AiRequestUnderstandingService -> AiIntentPlanValidator -> AiOperationExecutor -> BusinessResponseFormatter`

Knowledge questions use `KnowledgeGroundedAnswerService` and the existing retrieval/citation services.

LangGraph4j has been removed from active production and test source:
- Removed `ErpAiAgentService`, `ErpAiGraphNodes`, `ErpAiGraphState`, and `ErpAiGraphWorkflow`.
- Removed graph-framework imports and graph-runtime-dependent legacy tests.
- Updated `TransactionalPaginationTest` to construct `AiAssistantService` with `BusinessAssistantEngine`.
- `pom.xml` contains no LangGraph4j dependency. Spring AI remains the model integration.

The existing `BusinessAssistantEngine` already performs deterministic planning, validation, read-only operation execution, response formatting, knowledge retrieval, and follow-up context resolution. It is the active orchestration implementation; do not reintroduce the deleted graph classes.

## Build verification
A Maven compile was attempted from this environment, but the Maven wrapper could not download Maven 3.10.0 from Maven Central (`wget: Failed to fetch ...`). Therefore this archive is a source migration, **not a verified successful Maven build**. Run `.\mvnw.cmd -DskipTests compile` and `.\mvnw.cmd clean test` on the Windows development machine with Maven available/network access.

## Test migration note
Legacy tests coupled directly to LangGraph4j graph nodes/state/workflow were removed because their APIs no longer exist. They must be replaced with unit/integration tests for `BusinessAssistantEngine`, `AiRequestUnderstandingService`, `AiIntentPlanValidator`, `AiOperationExecutor`, and `KnowledgeGroundedAnswerService`. The non-graph test sources are retained.
