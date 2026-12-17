package com.autoparts.erp.common.exception;

public class AIRequestValidationException extends RuntimeException {
	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	public AIRequestValidationException(String message) {
        super(message);
    }

    public AIRequestValidationException(String message, Throwable cause) {
        super(message, cause);
    }

    public AIRequestValidationException(Throwable cause) {
        super(cause);
    }
}
