package com.autoparts.erp.ai.metadata;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Discovers the business schema visible to the dedicated AI database account.
 *
 * <p>Discovery is deliberately based on PostgreSQL metadata and database
 * privileges, not on LLM-provided identifiers. The database role remains the
 * final authority: this service never grants access and never uses the primary
 * application datasource.</p>
 */
@Service
public class BusinessSchemaCatalog {

    private static final Set<String> NEVER_EXPOSE_TABLES = Set.of(
            "users", "user_accounts", "user_security_tokens", "refresh_tokens",
            "permissions", "roles", "user_roles", "role_permissions",
            "password_reset_tokens", "email_verification_tokens"
    );

    private final JdbcTemplate jdbc;

    public BusinessSchemaCatalog(
            @Qualifier("aiToolJdbcTemplate") JdbcTemplate jdbc
    ) {
        this.jdbc = jdbc;
    }

    public BusinessSchemaSnapshot discover() {
        String schema = jdbc.queryForObject("SELECT current_schema()", String.class);
        String database = jdbc.queryForObject("SELECT current_database()", String.class);

        List<TableRow> tableRows = jdbc.query("""
                SELECT t.table_schema, t.table_name,
                       obj_description((quote_ident(t.table_schema)||'.'||quote_ident(t.table_name))::regclass) AS table_description
                FROM information_schema.tables t
                WHERE t.table_schema = current_schema()
                  AND t.table_type = 'BASE TABLE'
                  AND has_table_privilege(current_user,
                      quote_ident(t.table_schema)||'.'||quote_ident(t.table_name), 'SELECT')
                ORDER BY t.table_name
                """, (rs, rowNum) -> new TableRow(
                rs.getString("table_schema"),
                rs.getString("table_name"),
                rs.getString("table_description")
        ));

        Map<String, List<BusinessSchemaColumn>> columnsByTable = new LinkedHashMap<>();
        jdbc.query("""
                SELECT c.table_name, c.column_name, c.data_type,
                       (c.is_nullable = 'YES') AS nullable,
                       col_description((quote_ident(c.table_schema)||'.'||quote_ident(c.table_name))::regclass,
                                       c.ordinal_position) AS column_description
                FROM information_schema.columns c
                WHERE c.table_schema = current_schema()
                  AND has_column_privilege(current_user,
                      quote_ident(c.table_schema)||'.'||quote_ident(c.table_name),
                      c.column_name, 'SELECT')
                ORDER BY c.table_name, c.ordinal_position
                """, rs -> {
            String table = rs.getString("table_name");
            if (!isSensitiveTable(table) && !isSensitiveColumn(rs.getString("column_name"))) {
                columnsByTable.computeIfAbsent(table, ignored -> new ArrayList<>())
                        .add(new BusinessSchemaColumn(
                                rs.getString("column_name"),
                                rs.getString("data_type"),
                                rs.getBoolean("nullable"),
                                rs.getString("column_description")
                        ));
            }
        });

        List<BusinessSchemaTable> tables = tableRows.stream()
                .filter(row -> !isSensitiveTable(row.name()))
                .filter(row -> columnsByTable.containsKey(row.name()))
                .map(row -> new BusinessSchemaTable(
                        row.schema(), row.name(), row.description(),
                        columnsByTable.getOrDefault(row.name(), List.of())
                ))
                .toList();

        Set<String> visibleNames = tables.stream().map(BusinessSchemaTable::name).collect(Collectors.toSet());
        List<BusinessSchemaRelationship> relationships = jdbc.query("""
                SELECT tc.table_name AS source_table,
                       kcu.column_name AS source_column,
                       ccu.table_name AS target_table,
                       ccu.column_name AS target_column
                FROM information_schema.table_constraints tc
                JOIN information_schema.key_column_usage kcu
                  ON tc.constraint_catalog = kcu.constraint_catalog
                 AND tc.constraint_schema = kcu.constraint_schema
                 AND tc.constraint_name = kcu.constraint_name
                 AND tc.table_name = kcu.table_name
                JOIN information_schema.constraint_column_usage ccu
                  ON ccu.constraint_catalog = tc.constraint_catalog
                 AND ccu.constraint_schema = tc.constraint_schema
                 AND ccu.constraint_name = tc.constraint_name
                WHERE tc.constraint_type = 'FOREIGN KEY'
                  AND tc.constraint_schema = current_schema()
                ORDER BY tc.table_name, kcu.ordinal_position
                """, (rs, rowNum) -> new BusinessSchemaRelationship(
                rs.getString("source_table"),
                rs.getString("source_column"),
                rs.getString("target_table"),
                rs.getString("target_column")
        )).stream()
                .filter(r -> visibleNames.contains(r.sourceTable())
                        && visibleNames.contains(r.targetTable())
                        && !isSensitiveColumn(r.sourceColumn())
                        && !isSensitiveColumn(r.targetColumn()))
                .toList();

        return new BusinessSchemaSnapshot(database, schema, Instant.now(), tables, relationships);
    }

    private static boolean isSensitiveTable(String table) {
        return table == null || NEVER_EXPOSE_TABLES.contains(table.toLowerCase());
    }

    private static boolean isSensitiveColumn(String column) {
        if (column == null) return true;
        String value = column.toLowerCase();
        return value.contains("password") || value.contains("secret")
                || value.contains("token") || value.contains("credential")
                || value.contains("private_key") || value.contains("api_key");
    }

    private record TableRow(String schema, String name, String description) {}
}
