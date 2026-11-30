package com.autoparts.erp.ai.metadata;

import java.util.List;

public record BusinessSchemaTable(
        String schema,
        String name,
        String description,
        List<BusinessSchemaColumn> columns
) {
    public BusinessSchemaTable {
        columns = columns == null ? List.of() : List.copyOf(columns);
    }
}
