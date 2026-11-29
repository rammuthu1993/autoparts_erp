package com.autoparts.erp.ai.runtime.tool;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AiReadToolRegistryTest {
    @Test void onlyRegisteredCapabilitiesCanBeResolved() {
        AiReadTool tool = new StubTool("product_lookup");
        AiReadToolRegistry registry = new AiReadToolRegistry(List.of(tool));
        assertSame(tool, registry.require("product_lookup"));
        assertThrows(IllegalArgumentException.class, () -> registry.require("arbitrary_sql"));
    }

    @Test void duplicateNamesFailFast() {
        assertThrows(IllegalStateException.class, () -> new AiReadToolRegistry(
                List.of(new StubTool("duplicate"), new StubTool("duplicate"))));
    }

    private record StubTool(String name) implements AiReadTool {
        public String description() { return "test"; }
        public Map<String, String> argumentSchema() { return Map.of(); }
        public AiToolResult execute(Map<String, Object> args, com.autoparts.erp.ai.security.ErpAiExecutionContext ctx) {
            return new AiToolResult(name, true, "ok", List.of(), null);
        }
    }
}
