package com.autoparts.erp.ai.runtime.tool;

import org.springframework.stereotype.Component;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Explicit allowlist; model output can select registered tools only. */
@Component
public class AiReadToolRegistry {
    private final Map<String, AiReadTool> tools;

    public AiReadToolRegistry(Collection<AiReadTool> registeredTools) {
        Map<String, AiReadTool> index = new LinkedHashMap<>();
        for (AiReadTool tool : registeredTools) {
            if (tool.name() == null || tool.name().isBlank()) {
                throw new IllegalStateException("AI tool name cannot be blank");
            }
            if (index.putIfAbsent(tool.name(), tool) != null) {
                throw new IllegalStateException("Duplicate AI tool registration: " + tool.name());
            }
        }
        this.tools = Map.copyOf(index);
    }

    public AiReadTool require(String name) {
        AiReadTool tool = tools.get(name);
        if (tool == null) throw new IllegalArgumentException("Unsupported ERP capability: " + name);
        return tool;
    }

    public Collection<AiReadTool> all() { return tools.values(); }
}
