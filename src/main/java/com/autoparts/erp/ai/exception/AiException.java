package com.autoparts.erp.ai.exception;

/**
 * Base type for expected AI application failures.
 *
 * <p>HTTP status mapping belongs in the API exception handler, not in this
 * application-layer exception hierarchy.</p>
 */
public abstract class AiException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String errorCode;

    protected AiException(String errorCode, String message) {
        super(message);
        this.errorCode = requireErrorCode(errorCode);
    }

    protected AiException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = requireErrorCode(errorCode);
    }

    public final String errorCode() {
        return errorCode;
    }

    private static String requireErrorCode(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("AI error code is required.");
        }
        return value;
    }
}
