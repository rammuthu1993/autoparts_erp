package com.autoparts.erp.ai.metadata;

public record BusinessSchemaColumn(
        String name,
        String dataType,
        boolean nullable,
        String description
) {}
