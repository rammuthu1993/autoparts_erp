package com.autoparts.erp.ai.exception;

/**
 * Raised when a caller exceeds the configured AI request rate limit.
 */
public final class AiRateLimitExceededException extends AiException {

    private static final long serialVersionUID = 1L;

    public static final String ERROR_CODE = "AI_RATE_LIMIT_EXCEEDED";

    private final long retryAfterSeconds;

    public AiRateLimitExceededException(
            String message,
            long retryAfterSeconds
    ) {
        super(ERROR_CODE, requireMessage(message));
        if (retryAfterSeconds < 1) {
            throw new IllegalArgumentException(
                    "retryAfterSeconds must be at least 1."
            );
        }
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }

    private static String requireMessage(String message) {
        if (message == null || message.isBlank()) {
            return "AI request limit exceeded. Please retry later.";
        }
        return message;
    }
}
