# Autoparts ERP AI test suite

This archive contains focused unit tests for the current AI implementation under:

`src/test/java/com/autoparts/erp/ai`

All test classes use the single `com.autoparts.erp.ai` package as requested. They test the current source packages (`application`, `business`, `conversation`, `dto`, `exception`, `intelligence`, `rag`, `security`, and `persistence`) through imports.

## Installation

1. Remove the stale `src/test/java/com/autoparts/erp/ai` directory from your working tree.
2. Extract this archive at the project root.
3. Run `./mvnw test` on your development machine.

Do not merge this archive over the old test tree without first removing obsolete tests. The uploaded project ZIP contains tests referencing deleted legacy AI classes and duplicate test concepts; those tests belong to the previous architecture and will not compile against the current source tree.

## Scope

The suite covers:
- Authenticated user context construction and immutability
- Intent plan normalization
- ERP query plan validation and bounds
- Business tool result immutability
- Conversation history budget
- Rate limiting and per-conversation execution guard
- Knowledge chunking, domain invariants, retrieval role allowlist, and text ingestion
- Chat application orchestration and ownership checks
- JDBC conversation persistence SQL shape and bound parameters
- DTO and exception invariants

## Integration tests still required

The following need a PostgreSQL test database (ideally Testcontainers or a dedicated CI PostgreSQL service):
- Flyway schema compatibility
- Conversation create/message/archive concurrency
- Pagination and owner isolation
- Knowledge document version allocation and approval transaction
- Full-text search and role-filtered retrieval
- AI reader database role SELECT-only grants and query timeout enforcement

The tests do not call a live LLM provider. Intent and query-planner model interactions should be tested separately with Spring AI `ChatClient` mocks or a provider-compatible stub.
