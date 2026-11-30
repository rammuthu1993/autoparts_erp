package com.autoparts.erp.ai.business;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable result envelope for one verified ERP read operation.
 *
 * <p>Rows are copied defensively. Null database values are preserved because
 * SQL result sets legitimately contain nullable columns.</p>
 */
public record BusinessToolResult(
        BusinessOperation operation,
        String description,
        List<Map<String, Object>> rows
) {
    public BusinessToolResult {
        operation = Objects.requireNonNull(operation, "operation is required");
        description = description == null ? "" : description.trim();

        if (rows == null || rows.isEmpty()) {
            rows = List.of();
        } else {
            List<Map<String, Object>> safeRows = new ArrayList<>(rows.size());
            for (Map<String, Object> row : rows) {
                Map<String, Object> copy = row == null
                        ? Map.of()
                        : Collections.unmodifiableMap(new LinkedHashMap<>(row));
                safeRows.add(copy);
            }
            rows = List.copyOf(safeRows);
        }
    }
}
