package com.autoparts.erp.ai.query;

import com.autoparts.erp.ai.metadata.BusinessSchemaCatalog;
import com.autoparts.erp.ai.metadata.BusinessSchemaSnapshot;
import com.autoparts.erp.ai.security.AiUserContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Executes dynamic business queries after fresh metadata validation and
 * table-domain authorization. Business reads use the dedicated AI reader;
 * permission checks use the primary datasource.
 */
@Service
public class DynamicBusinessQueryExecutor {

    private final NamedParameterJdbcTemplate readOnlyJdbc;
    private final NamedParameterJdbcTemplate authorizationJdbc;
    private final BusinessSchemaCatalog schemaCatalog;
    private final DynamicBusinessSqlCompiler compiler;

    public DynamicBusinessQueryExecutor(
            @Qualifier("aiToolNamedParameterJdbcTemplate") NamedParameterJdbcTemplate readOnlyJdbc,
            @Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate authorizationJdbc,
            BusinessSchemaCatalog schemaCatalog,
            DynamicBusinessSqlCompiler compiler
    ) {
        this.readOnlyJdbc = Objects.requireNonNull(readOnlyJdbc);
        this.authorizationJdbc = Objects.requireNonNull(authorizationJdbc);
        this.schemaCatalog = Objects.requireNonNull(schemaCatalog);
        this.compiler = Objects.requireNonNull(compiler);
    }

    public DynamicBusinessQueryResult execute(DynamicBusinessQueryPlan plan, AiUserContext user) {
        Objects.requireNonNull(plan, "query plan is required");
        Objects.requireNonNull(user, "authenticated user context is required");
        if (user.subject() == null || user.subject().isBlank()) {
            throw new AccessDeniedException("An authenticated ERP user is required.");
        }
        if (!plan.clarification().isBlank()) {
            throw new IllegalArgumentException("A clarification plan cannot be executed.");
        }

        // Re-discover immediately before compilation/execution to reduce stale-schema risk.
        BusinessSchemaSnapshot currentSchema = schemaCatalog.discover();
        Set<String> requiredPermissions = new TreeSet<>();
        for (String table : plan.tables()) {
            requiredPermissions.add(permissionForTable(table));
        }
        for (String permission : requiredPermissions) {
            assertPermission(user.subject(), permission);
        }

        DynamicBusinessSqlCompiler.CompiledBusinessQuery compiled =
                compiler.compile(plan, currentSchema);
        List<Map<String, Object>> rows = readOnlyJdbc.queryForList(
                compiled.sql(), compiled.parameters());
        return new DynamicBusinessQueryResult(
                plan.intent(), rows, rows.size(), plan.limit(), currentSchema.discoveredAt());
    }

    private void assertPermission(String username, String permission) {
        String sql = """
                WITH active_roles AS (
                    SELECT r.id, r.name
                    FROM users u
                    JOIN user_roles ur ON ur.user_id = u.id
                    JOIN roles r ON r.id = ur.role_id
                    WHERE LOWER(u.username) = LOWER(:username)
                      AND u.enabled = TRUE
                ), admin_role AS (
                    SELECT COALESCE(BOOL_OR(name = 'ADMIN'), FALSE) AS is_admin
                    FROM active_roles
                )
                SELECT p.code
                FROM permissions p CROSS JOIN admin_role a
                WHERE p.code = :permission
                  AND p.enabled = TRUE
                  AND (a.is_admin OR EXISTS (
                      SELECT 1
                      FROM role_permissions rp
                      JOIN active_roles ar ON ar.id = rp.role_id
                      WHERE rp.permission_id = p.id
                  ))
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("username", username)
                .addValue("permission", permission);
        if (authorizationJdbc.queryForList(sql, params).isEmpty()) {
            throw new AccessDeniedException("You are not authorized to view this ERP information.");
        }
    }

    /**
     * Fail-closed permission mapping. Unknown business tables are not queryable
     * until an explicit permission mapping is added.
     */
    static String permissionForTable(String table) {
        String name = table == null ? "" : table.toLowerCase(Locale.ROOT);
        // More restrictive subdomains must be checked before broad domain matches.
        if (matches(name, "customer_ledger", "customer_payment_ledger")) return "CUSTOMERS.LEDGER_VIEW";
        if (matches(name, "supplier_ledger", "supplier_payment_ledger", "supplier_credit")) return "SUPPLIERS.LEDGER_VIEW";
        if (matches(name, "sales_ledger")) return "SALES.LEDGER_VIEW";
        if (matches(name, "purchase_ledger")) return "PURCHASES.LEDGER_VIEW";
        if (matches(name, "purchase_payment", "supplier_payment")) return "PURCHASES.PAYMENT_VIEW";
        if (matches(name, "expense_categor")) return "EXPENSE_CATEGORIES.VIEW";
        if (matches(name, "daily_closing", "day_closing")) return "DAILY_CLOSING.VIEW";
        if (matches(name, "sales_return", "sales_refund", "refund")) return "SALES_RETURNS.VIEW";
        if (matches(name, "purchase_return", "supplier_return")) return "PURCHASE_RETURNS.VIEW";
        if (matches(name, "product", "brand", "categor")) return "PRODUCTS.VIEW";
        if (matches(name, "inventory", "stock", "warehouse", "bin", "movement", "adjustment")) return "INVENTORY.VIEW";
        if (matches(name, "sales", "invoice", "sale_item", "sale_payment", "pos")) return "SALES.VIEW";
        if (matches(name, "purchase", "grn", "goods_receipt")) return "PURCHASES.VIEW";
        if (matches(name, "customer", "receivable")) return "CUSTOMERS.VIEW";
        if (matches(name, "supplier", "vendor", "payable")) return "SUPPLIERS.VIEW";
        if (matches(name, "expense")) return "EXPENSES.VIEW";
        if (matches(name, "cash", "register", "shift")) return "CASH_REGISTER.VIEW";
        if (matches(name, "tax", "gst")) return "TAX_RATES.VIEW";
        if (matches(name, "audit")) return "AUDIT_LOGS.VIEW";
        if (matches(name, "setting", "company_profile", "financial_year")) return "SETTINGS.BUSINESS_PROFILE.VIEW";
        if (matches(name, "report", "analytics", "metric")) return "REPORTS.VIEW";
        throw new AccessDeniedException("This business data source has no configured AI permission mapping.");
    }

    private static boolean matches(String table, String... terms) {
        for (String term : terms) {
            if (table.contains(term)) return true;
        }
        return false;
    }

    public record DynamicBusinessQueryResult(
            String intent,
            List<Map<String, Object>> rows,
            int rowCount,
            int appliedLimit,
            java.time.Instant schemaDiscoveredAt
    ) {
        public DynamicBusinessQueryResult {
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }
}
