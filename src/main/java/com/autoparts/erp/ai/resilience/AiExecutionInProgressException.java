package com.autoparts.erp.ai.resilience;

public class AiExecutionInProgressException extends RuntimeException {
    public AiExecutionInProgressException(String message) {
        super(message);
    }
}
