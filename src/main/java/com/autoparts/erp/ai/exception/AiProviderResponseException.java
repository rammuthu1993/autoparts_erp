package com.autoparts.erp.ai.exception;

/**
 * Raised when an AI provider returns an unusable, malformed, or otherwise
 * unsuccessful response that is not classified as a timeout.
 *
 * <p>Do not expose provider response bodies, credentials, or raw internal
 * exception messages to API clients.</p>
 */
public final class AiProviderResponseException extends AiException {

    private static final long serialVersionUID = 1L;

    public static final String ERROR_CODE = "AI_PROVIDER_RESPONSE_ERROR";

    public AiProviderResponseException(String message, Throwable cause) {
        super(ERROR_CODE, requireMessage(message), cause);
    }

    public AiProviderResponseException(String message) {
        super(ERROR_CODE, requireMessage(message));
    }

    private static String requireMessage(String message) {
        if (message == null || message.isBlank()) {
            return "The AI provider could not complete the request.";
        }
        return message;
    }
}
