package com.autoparts.erp.ai.model;

import java.util.List;
import java.util.Map;

public record ToolResult(
        String toolName,
        String domain,
        String description,
        List<Map<String, Object>> rows
) {
}
