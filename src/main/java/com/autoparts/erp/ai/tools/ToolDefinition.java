package com.autoparts.erp.ai.tools;

/**
 * Metadata definition for a read-only ERP business tool.
 */
public record ToolDefinition(
        String name,
        String domain,
        String requiredPermission,
        String description
) {
}
