# AI Chatbot — Plan 1 implementation

## What is included
- A fresh `com.autoparts.erp.ai` package; the previous AI production and test packages were removed from this project copy.
- Spring AI `ChatClient` configuration and structured intent classification.
- Deterministic orchestration that separates general chat from ERP-data and internal-knowledge requests.
- Authenticated user context derived from Spring Security only.
- Conversation ownership checks on every conversation operation.
- JDBC persistence using the existing `ai_conversations` and `ai_messages` schema.
- Bounded recent conversation history (20 messages).
- Safe pagination and allowlisted SQL sort columns.
- Per-user fixed-window request rate limiting.
- Fixed lock striping to prevent simultaneous processing of the same conversation.
- Existing `/api/v1/ai` route shapes retained for chat, conversations, paged conversations, messages, rename, archive and cancel.
- Compatibility exception classes retained because the shared `GlobalExceptionHandler` references four exception types from the AI package.
- Fresh test package with unit tests for application service, intent plan immutability, authentication context, request limiting and per-conversation execution guard.

## Explicit Plan 1 limitations
This is the first increment, not the complete chatbot:
- Live ERP tools are not yet implemented. ERP-data questions receive an explicit non-fabrication response.
- PostgreSQL RAG ingestion/retrieval/citations are not yet implemented in the new package.
- Cancellation endpoint is preserved but returns HTTP 409 while no cancellable asynchronous execution is active.
- Conversation summaries, robust entity-reference resolution and multi-intent execution are deferred to subsequent increments.
- Full frontend compatibility cannot be verified because the uploaded backend ZIP contains no frontend source.

## Data preservation
Existing Flyway migrations and database schema are not deleted or rewritten. This implementation uses the existing `ai_conversations` and `ai_messages` tables. No database migration is required for this first increment.

## Build and test
Project targets Java 25. Run from backend root:
```powershell
java -version
.\mvnw.cmd clean test
```
The package was statically inspected, but Maven compilation and test execution were not possible in the editing environment because it runs Java 21 and Maven wrapper distribution download is unavailable. Do not deploy until the commands above pass on Java 25.
