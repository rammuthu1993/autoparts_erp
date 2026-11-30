package com.autoparts.erp.ai.metadata;

import java.time.Instant;
import java.util.List;

public record BusinessSchemaSnapshot(
        String database,
        String schema,
        Instant discoveredAt,
        List<BusinessSchemaTable> tables,
        List<BusinessSchemaRelationship> relationships
) {
    public BusinessSchemaSnapshot {
        tables = tables == null ? List.of() : List.copyOf(tables);
        relationships = relationships == null ? List.of() : List.copyOf(relationships);
    }

    public boolean isEmpty() {
        return tables.isEmpty();
    }
}
