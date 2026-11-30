package com.autoparts.erp.ai.exception;

/**
 * Raised when an AI provider request exceeds its configured time limit.
 */
public final class AiProviderTimeoutException extends AiException {

    private static final long serialVersionUID = 1L;

    public static final String ERROR_CODE = "AI_PROVIDER_TIMEOUT";

    public AiProviderTimeoutException(String message, Throwable cause) {
        super(ERROR_CODE, requireMessage(message), cause);
    }

    public AiProviderTimeoutException(String message) {
        super(ERROR_CODE, requireMessage(message));
    }

    private static String requireMessage(String message) {
        if (message == null || message.isBlank()) {
            return "The AI provider request timed out.";
        }
        return message;
    }
}
