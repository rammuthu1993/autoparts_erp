package com.autoparts.erp.ai.model;

public record ExecutionOutcome(
        ToolInvocation invocation,
        ToolResult result,
        String errorMessage
) {
    public boolean success() {
        return result != null && errorMessage == null;
    }
}
