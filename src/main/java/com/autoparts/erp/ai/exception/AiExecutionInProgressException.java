package com.autoparts.erp.ai.exception;

/**
 * Raised when another execution is already active for the conversation.
 */
public final class AiExecutionInProgressException extends AiException {

    private static final long serialVersionUID = 1L;

    public static final String ERROR_CODE = "AI_EXECUTION_IN_PROGRESS";

    public AiExecutionInProgressException() {
        super(
                ERROR_CODE,
                "A request is already running for this conversation."
        );
    }

    /**
     * @deprecated Prefer the no-argument constructor for a consistent,
     * non-sensitive client-facing message.
     */
    @Deprecated(since = "1.0", forRemoval = false)
    public AiExecutionInProgressException(String message) {
        super(ERROR_CODE, requireMessage(message));
    }

    private static String requireMessage(String message) {
        if (message == null || message.isBlank()) {
            return "A request is already running for this conversation.";
        }
        return message;
    }
}
