package com.autoparts.erp.ai.runtime.tool;

import java.util.List;
import java.util.Map;

/** Normalized evidence returned by a trusted ERP tool. */
public record AiToolResult(String toolName, boolean successful, String summary,
                           List<Map<String, Object>> rows, String errorCode) {
    public AiToolResult {
        rows = rows == null ? List.of() : rows.stream().map(Map::copyOf).toList();
        summary = summary == null ? "" : summary;
    }

    public static AiToolResult failure(String toolName, String errorCode, String safeMessage) {
        return new AiToolResult(toolName, false, safeMessage, List.of(), errorCode);
    }
}
