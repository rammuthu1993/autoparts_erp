package com.autoparts.erp.ai.runtime.tool;

import com.autoparts.erp.ai.security.ErpAiExecutionContext;
import java.util.Map;

/** Server-owned read-only capability. Implementations must use fixed parameterized SQL. */
public interface AiReadTool {
    String name();
    String description();
    Map<String, String> argumentSchema();
    AiToolResult execute(Map<String, Object> arguments, ErpAiExecutionContext context);
}
