package com.autoparts.erp.ai.runtime.plan;

import java.util.Map;

/** A proposed call to a named, server-registered read-only ERP capability. */
public record AiToolCall(String toolName, Map<String, Object> arguments) {
    public AiToolCall {
        if (toolName == null || toolName.isBlank()) {
            throw new IllegalArgumentException("toolName is required");
        }
        arguments = arguments == null ? Map.of() : Map.copyOf(arguments);
    }
}
