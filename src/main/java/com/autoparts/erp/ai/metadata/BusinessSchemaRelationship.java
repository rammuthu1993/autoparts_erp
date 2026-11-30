package com.autoparts.erp.ai.metadata;

public record BusinessSchemaRelationship(
        String sourceTable,
        String sourceColumn,
        String targetTable,
        String targetColumn
) {}
