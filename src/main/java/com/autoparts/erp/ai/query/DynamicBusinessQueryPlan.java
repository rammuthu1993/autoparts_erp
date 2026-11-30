package com.autoparts.erp.ai.query;

import java.util.List;

/**
 * Declarative query intent. Contains identifiers and values, never executable SQL.
 */
public record DynamicBusinessQueryPlan(
        String intent,
        List<String> tables,
        List<SelectedField> fields,
        List<Filter> filters,
        List<String> groupBy,
        List<Sort> orderBy,
        Integer limit,
        String clarification
) {
    public DynamicBusinessQueryPlan {
        intent = intent == null ? "business_query" : intent;
        tables = tables == null ? List.of() : List.copyOf(tables);
        fields = fields == null ? List.of() : List.copyOf(fields);
        filters = filters == null ? List.of() : List.copyOf(filters);
        groupBy = groupBy == null ? List.of() : List.copyOf(groupBy);
        orderBy = orderBy == null ? List.of() : List.copyOf(orderBy);
        limit = limit == null ? 50 : limit;
        clarification = clarification == null ? "" : clarification;
    }

    public record SelectedField(String column, String aggregation, String alias) {}
    public record Filter(String column, String operator, String value) {}
    public record Sort(String column, String direction) {}
}
