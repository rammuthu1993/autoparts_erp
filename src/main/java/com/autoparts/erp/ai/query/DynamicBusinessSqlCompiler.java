package com.autoparts.erp.ai.query;

import com.autoparts.erp.ai.metadata.*;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Compiles a validated declarative plan into parameterized PostgreSQL SQL.
 * Only identifiers resolved from the live metadata snapshot are interpolated.
 */
@Component
public class DynamicBusinessSqlCompiler {

    public CompiledBusinessQuery compile(DynamicBusinessQueryPlan plan, BusinessSchemaSnapshot schema) {
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(schema, "schema");
        if (!plan.clarification().isBlank()) {
            throw new IllegalArgumentException("Cannot compile a clarification plan");
        }

        Map<String, BusinessSchemaTable> tables = new HashMap<>();
        schema.tables().forEach(t -> tables.put(t.name().toLowerCase(Locale.ROOT), t));
        LinkedHashSet<String> requested = new LinkedHashSet<>();
        for (String table : plan.tables()) {
            String key = table.toLowerCase(Locale.ROOT);
            if (!tables.containsKey(key)) throw new IllegalArgumentException("Unknown table");
            requested.add(key);
        }
        if (requested.isEmpty() || plan.fields().isEmpty()) throw new IllegalArgumentException("Empty query");

        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder sql = new StringBuilder("SELECT ");
        List<String> selections = new ArrayList<>();
        int fieldIndex = 0;
        for (DynamicBusinessQueryPlan.SelectedField field : plan.fields()) {
            String column = quoteQualified(field.column(), requested, tables);
            String aggregation = normalize(field.aggregation(), "NONE");
            String expression = switch (aggregation) {
                case "NONE" -> column;
                case "COUNT" -> "COUNT(" + column + ")";
                case "COUNT_DISTINCT" -> "COUNT(DISTINCT " + column + ")";
                case "SUM", "AVG", "MIN", "MAX" -> aggregation + "(" + column + ")";
                default -> throw new IllegalArgumentException("Unsupported aggregation");
            };
            selections.add(expression + " AS " + quote("field_" + fieldIndex++));
        }
        sql.append(String.join(", ", selections));

        String root = requested.iterator().next();
        Set<String> joined = new LinkedHashSet<>();
        Set<String> remaining = new LinkedHashSet<>(requested);
        joined.add(root);
        remaining.remove(root);
        sql.append(" FROM ").append(quote(schema.schema())).append(".").append(quote(tables.get(root).name()));

        while (!remaining.isEmpty()) {
            String next = null;
            BusinessSchemaRelationship edge = null;
            for (String candidate : remaining) {
                edge = findJoinEdge(joined, candidate, schema.relationships());
                if (edge != null) {
                    next = candidate;
                    break;
                }
            }
            if (next == null || edge == null) throw new IllegalArgumentException("No approved join path");
            String source = edge.sourceTable().toLowerCase(Locale.ROOT);
            String target = edge.targetTable().toLowerCase(Locale.ROOT);
            String leftTable = source.equals(next) ? target : source;
            String leftColumn = source.equals(next) ? edge.targetColumn() : edge.sourceColumn();
            String rightColumn = source.equals(next) ? edge.sourceColumn() : edge.targetColumn();
            sql.append(" JOIN ").append(quote(schema.schema())).append(".")
                    .append(quote(tables.get(next).name()))
                    .append(" ON ").append(quote(leftTable)).append(".").append(quote(leftColumn))
                    .append(" = ").append(quote(next)).append(".").append(quote(rightColumn));
            joined.add(next);
            remaining.remove(next);
        }

        List<String> where = new ArrayList<>();
        int filterIndex = 0;
        for (DynamicBusinessQueryPlan.Filter filter : plan.filters()) {
            String column = quoteQualified(filter.column(), requested, tables);
            String operator = normalize(filter.operator(), "");
            String parameter = "filter_" + filterIndex++;
            switch (operator) {
                case "IS_NULL" -> where.add(column + " IS NULL");
                case "IS_NOT_NULL" -> where.add(column + " IS NOT NULL");
                case "IN", "NOT_IN" -> {
                    List<String> values = splitValues(filter.value());
                    if (values.isEmpty() || values.size() > 100) throw new IllegalArgumentException("Invalid IN values");
                    List<String> names = new ArrayList<>();
                    for (int i = 0; i < values.size(); i++) {
                        String name = parameter + "_" + i;
                        names.add(":" + name);
                        params.addValue(name, values.get(i));
                    }
                    where.add(column + (operator.equals("IN") ? " IN (" : " NOT IN (")
                            + String.join(", ", names) + ")");
                }
                case "BETWEEN" -> {
                    String[] range = filter.value() == null ? new String[0] : filter.value().split("\\|", 2);
                    if (range.length != 2) throw new IllegalArgumentException("BETWEEN value must contain two values separated by |");
                    where.add(column + " BETWEEN :" + parameter + "_from AND :" + parameter + "_to");
                    params.addValue(parameter + "_from", range[0].trim());
                    params.addValue(parameter + "_to", range[1].trim());
                }
                default -> {
                    String sqlOperator = switch (operator) {
                        case "=" -> "="; case "!=" -> "<>"; case ">" -> ">";
                        case ">=" -> ">="; case "<" -> "<"; case "<=" -> "<=";
                        case "LIKE" -> "LIKE"; case "ILIKE" -> "ILIKE";
                        default -> throw new IllegalArgumentException("Unsupported filter operator");
                    };
                    where.add(column + " " + sqlOperator + " :" + parameter);
                    params.addValue(parameter, filter.value());
                }
            }
        }
        if (!where.isEmpty()) sql.append(" WHERE ").append(String.join(" AND ", where));

        if (!plan.groupBy().isEmpty()) {
            List<String> groups = plan.groupBy().stream()
                    .map(c -> quoteQualified(c, requested, tables)).toList();
            sql.append(" GROUP BY ").append(String.join(", ", groups));
        }
        if (!plan.orderBy().isEmpty()) {
            List<String> sorts = new ArrayList<>();
            for (DynamicBusinessQueryPlan.Sort sort : plan.orderBy()) {
                String direction = normalize(sort.direction(), "");
                if (!Set.of("ASC", "DESC").contains(direction)) throw new IllegalArgumentException("Invalid sort direction");
                sorts.add(quoteQualified(sort.column(), requested, tables) + " " + direction);
            }
            sql.append(" ORDER BY ").append(String.join(", ", sorts));
        }
        int limit = Math.max(1, Math.min(plan.limit(), 200));
        sql.append(" LIMIT ").append(limit);
        return new CompiledBusinessQuery(sql.toString(), params);
    }

    private static BusinessSchemaRelationship findJoinEdge(
            Set<String> joined, String next, List<BusinessSchemaRelationship> relationships) {
        for (BusinessSchemaRelationship r : relationships) {
            String a = r.sourceTable().toLowerCase(Locale.ROOT);
            String b = r.targetTable().toLowerCase(Locale.ROOT);
            if ((a.equals(next) && joined.contains(b)) || (b.equals(next) && joined.contains(a))) return r;
        }
        return null;
    }

    private static String quoteQualified(String qualified, Set<String> requested,
                                         Map<String, BusinessSchemaTable> tables) {
        if (qualified == null) throw new IllegalArgumentException("Missing column");
        String[] parts = qualified.split("\\.", -1);
        if (parts.length != 2) throw new IllegalArgumentException("Column must be table-qualified");
        String table = parts[0].toLowerCase(Locale.ROOT);
        if (!requested.contains(table) || !tables.containsKey(table)) throw new IllegalArgumentException("Column table not selected");
        String actualColumn = tables.get(table).columns().stream()
                .map(BusinessSchemaColumn::name)
                .filter(c -> c.equalsIgnoreCase(parts[1]))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Unknown column"));
        return quote(tables.get(table).name()) + "." + quote(actualColumn);
    }

    private static String quote(String identifier) {
        if (identifier == null || !identifier.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IllegalArgumentException("Invalid database identifier");
        }
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    private static List<String> splitValues(String value) {
        if (value == null || value.isBlank()) return List.of();
        return Arrays.stream(value.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }

    private static String normalize(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim().toUpperCase(Locale.ROOT);
    }

    public record CompiledBusinessQuery(String sql, MapSqlParameterSource parameters) {}
}
