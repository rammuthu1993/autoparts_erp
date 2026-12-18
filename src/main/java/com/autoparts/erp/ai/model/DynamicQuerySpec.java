package com.autoparts.erp.ai.model;

import java.util.List;

public record DynamicQuerySpec(
        String table,
        List<String> columns,
        String joinTable,
        String joinLeftCol,
        String joinRightCol,
        int limit
) {
}
