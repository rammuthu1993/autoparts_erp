package com.autoparts.erp.ai.runtime.tool;

import com.autoparts.erp.ai.security.ErpAiExecutionContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;

/** First native read-only ERP tool in the replacement module. */
@Component
public class ProductReadTool implements AiReadTool {
    private final JdbcTemplate jdbc;

    public ProductReadTool(@Qualifier("aiToolJdbcTemplate") JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public String name() { return "product_lookup"; }
    @Override public String description() {
        return "Search active products by product code, part number or name; count active products; or list products below minimum stock. Arguments: action (search|count|low_stock), search_text for search.";
    }
    @Override public Map<String, String> argumentSchema() {
        return Map.of("action", "string: search, count, or low_stock", "search_text", "optional string for search");
    }

    @Override
    public AiToolResult execute(Map<String, Object> arguments, ErpAiExecutionContext context) {
        if (context == null) throw new SecurityException("Authenticated AI execution context is required");
        context.requireAnyRole("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_CASHIER");
        String action = String.valueOf(arguments.getOrDefault("action", "search")).toLowerCase(java.util.Locale.ROOT);
        return switch (action) {
            case "count" -> count();
            case "low_stock" -> lowStock();
            case "search" -> search(arguments.get("search_text"));
            default -> AiToolResult.failure(name(), "INVALID_ACTION", "That product lookup action is not supported.");
        };
    }

    private AiToolResult count() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM products WHERE active = TRUE", Long.class);
        return new AiToolResult(name(), true, "Active product record count", List.of(Map.of("active_product_count", count == null ? 0L : count)), null);
    }

    private AiToolResult lowStock() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT product_code, part_no, name, qty, minimum_stock, unit
              FROM products
             WHERE active = TRUE AND minimum_stock IS NOT NULL AND qty <= minimum_stock
             ORDER BY (minimum_stock - qty) DESC, product_code
             LIMIT 100
            """);
        return new AiToolResult(name(), true, "Products at or below their configured minimum stock", rows, null);
    }

    private AiToolResult search(Object rawSearch) {
        if (!(rawSearch instanceof String searchText) || searchText.isBlank()) {
            return AiToolResult.failure(name(), "MISSING_SEARCH_TEXT", "Please provide a product name, product code or part number.");
        }
        String pattern = "%" + searchText.trim().toLowerCase(java.util.Locale.ROOT) + "%";
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT product_code, part_no, name, qty, minimum_stock, unit, purchase_price, selling_price
              FROM products
             WHERE active = TRUE
               AND (LOWER(product_code) LIKE ? OR LOWER(part_no) LIKE ? OR LOWER(name) LIKE ?)
             ORDER BY product_code
             LIMIT 50
            """, pattern, pattern, pattern);
        return new AiToolResult(name(), true, "Product search results", rows, null);
    }
}
