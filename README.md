# AI exception hierarchy hardening patch

## Included

- `AiException.java` (new base exception)
- `AiConversationNotFoundException.java`
- `AiExecutionInProgressException.java`
- `AiProviderResponseException.java`
- `AiProviderTimeoutException.java`
- `AiRateLimitExceededException.java`

## Design

All expected AI application failures now extend `AiException`, which exposes a stable machine-readable `errorCode`. The exception hierarchy is independent of Spring MVC/HTTP status types.

Existing call sites remain source-compatible:
- `new AiConversationNotFoundException()`
- `new AiExecutionInProgressException(message)`
- `new AiProviderResponseException(message)`
- `new AiProviderResponseException(message, cause)`
- `new AiProviderTimeoutException(message, cause)`
- `new AiRateLimitExceededException(message, retryAfterSeconds)`

`AiExecutionInProgressException(String)` is retained but deprecated. Prefer its no-argument constructor to keep client-facing messages consistent.

## Required API integration

Because `AiConversationNotFoundException` no longer extends `ResponseStatusException`, map it centrally in the project's existing `@RestControllerAdvice`. Do not create a second advice class if one already exists.

Example mapping policy:

| Exception | HTTP status | Suggested error code |
|---|---:|---|
| `AiConversationNotFoundException` | 404 | `AI_CONVERSATION_NOT_FOUND` |
| `AiExecutionInProgressException` | 409 | `AI_EXECUTION_IN_PROGRESS` |
| `AiRateLimitExceededException` | 429 | `AI_RATE_LIMIT_EXCEEDED` |
| `AiProviderTimeoutException` | 504 | `AI_PROVIDER_TIMEOUT` |
| `AiProviderResponseException` | 502 | `AI_PROVIDER_RESPONSE_ERROR` |

Use a stable error response body, for example:
`timestamp`, `status`, `code`, `message`, `path`, and `correlationId`.

For rate limits, also set the HTTP `Retry-After` header from `retryAfterSeconds()`.

Never return stack traces, provider response bodies, SQL, secrets, or internal exception causes to clients. Log causes internally with a correlation ID.

## Important integration notes

1. Search for `catch (ResponseStatusException ...)` and handlers that depend on the old inheritance of `AiConversationNotFoundException`. Update them to catch `AiException` or the specific exception.
2. Check that no code relies on custom messages passed to `AiExecutionInProgressException(String)`. That constructor remains for compatibility but is deprecated.
3. Keep exception messages safe for logs and clients. Provider exceptions should use sanitized messages; attach the original cause for internal diagnostics.
4. `AiRateLimitExceededException` now rejects zero and negative retry intervals instead of silently changing them to one second.

## Verification

This patch is based on the five uploaded exception classes. It has not been compiled against the complete ERP project. Run:

```powershell
.\mvnw.cmd clean test
```
