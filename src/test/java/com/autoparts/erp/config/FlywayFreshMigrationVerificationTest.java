package com.autoparts.erp.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies that all consolidated Flyway database migrations execute cleanly and sequentially
 * from V1 through V11 against a genuinely empty dedicated PostgreSQL test database.
 *
 * Verifies both:
 * 1. Fresh database migration from scratch (V1 to V11), including all 63 tables, constraints,
 *    indexes, foreign keys, and V11 master/reference seed data.
 * 2. Incremental migration from V1 to V11 with pre-existing auth data preservation.
 *
 * Does NOT use pg_dump schema cloning.
 * NEVER connects to the development or production database.
 */
class FlywayFreshMigrationVerificationTest {

    private static final String TARGET_DB = "autoparts_erp_flyway_test";

    private static String setting(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) value = System.getenv(key);
        if (value == null || value.isBlank()) {
            if ("TEST_DB_URL".equals(key)) {
                return "jdbc:postgresql://localhost:5432/" + TARGET_DB;
            }
            if ("TEST_DB_USERNAME".equals(key)) {
                return resolveSecretProperty("TEST_DB_USERNAME", "flyway_test_user");
            }
            if ("TEST_DB_PASSWORD".equals(key)) {
                return resolveSecretProperty("DB_PASSWORD", "postgres");
            }
            throw new IllegalStateException(
                    "Missing required setting " + key
                    + ". Configure it explicitly for the destructive Flyway test.");
        }
        return value;
    }

    private static String resolveSecretProperty(String propertyKey, String defaultVal) {
        Path secretsPath = Path.of("config", "application-secrets.properties");
        if (Files.isRegularFile(secretsPath)) {
            try {
                Properties props = new Properties();
                try (InputStream in = Files.newInputStream(secretsPath)) {
                    props.load(in);
                }
                if (props.containsKey(propertyKey)) {
                    return props.getProperty(propertyKey);
                }
            } catch (Exception ignored) {
            }
        }
        return defaultVal;
    }

    private static void assertSafeDatabaseSettings(String jdbcUrl, String dbUser) {
        assertTrue(jdbcUrl.matches(
                        "^jdbc:postgresql://(?:localhost|127\\.0\\.0\\.1)(?::[0-9]+)?/" + TARGET_DB + "(?:\\?.*)?$"),
                "TEST_DB_URL must point only to " + TARGET_DB);
        assertFalse(jdbcUrl.toLowerCase().contains("prod"),
                "Production-like JDBC URLs are forbidden");
        assertTrue(dbUser.matches("[A-Za-z_][A-Za-z0-9_]*"),
                "TEST_DB_USERNAME must be a simple PostgreSQL role identifier");
        assertFalse("postgres".equalsIgnoreCase(dbUser),
                "Destructive migration tests must not use the default postgres account");
    }

    private static void assertDedicatedTestDatabase(Connection conn) throws Exception {
        try (ResultSet rs = conn.createStatement().executeQuery("SELECT current_database(), current_setting('server_version_num')")) {
            assertTrue(rs.next());
            assertEquals(TARGET_DB, rs.getString(1), "Refusing destructive migration test outside " + TARGET_DB);
        }
        try (ResultSet rs = conn.createStatement().executeQuery(
                "SELECT rolsuper FROM pg_roles WHERE rolname = current_user")) {
            assertTrue(rs.next(), "Migration test role must exist");
            assertFalse(rs.getBoolean(1), "Destructive migration tests must not use a PostgreSQL superuser");
        }
        String jdbcUrl = setting("TEST_DB_URL");
        assertTrue(jdbcUrl.matches(
                        "^jdbc:postgresql://(?:localhost|127\\.0\\.0\\.1)(?::[0-9]+)?/" + TARGET_DB + "(?:\\?.*)?$"),
                "TEST_DB_URL must point exactly to " + TARGET_DB);
        assertFalse(jdbcUrl.toLowerCase().contains("prod"), "Production-like URL is forbidden");
    }

    private static final java.util.List<String> EXPECTED_TABLES = java.util.List.of(
            "users", "roles", "user_roles", "permissions", "role_permissions",
            "refresh_tokens", "user_security_tokens",
            "units", "product_categories", "product_brands", "products",
            "product_price_history", "tax_rates", "product_tax_mapping",
            "customers", "suppliers",
            "purchases", "purchase_products", "purchase_payments",
            "purchase_returns", "purchase_return_products",
            "supplier_credits", "supplier_credit_applications", "supplier_refunds",
            "sales_statuses", "sales_payment_statuses", "sales_invoice_counters",
            "sales", "sales_products", "sales_payments",
            "sales_returns", "sales_return_products", "sales_refunds",
            "sales_invoice_cancellations", "sales_invoice_cancellation_items", "sales_cancellation_refunds",
            "inventory_movements", "inventory_adjustments",
            "cash_registers", "cash_register_sessions", "cash_register_movements",
            "expense_categories", "expenses",
            "daily_closings", "daily_closing_cash_registers",
            "audit_logs", "report_issue_resolutions", "report_targets",
            "business_profile_settings", "invoice_document_settings",
            "financial_year_settings", "audit_retention_settings", "api_idempotency_keys",
            "ai_conversations", "ai_messages", "ai_tool_runs", "ai_agent_runs",
            "ai_idempotency_keys", "ai_conversation_memory",
            "ai_security_audit_events", "ai_usage_metrics",
            "knowledge_documents", "knowledge_chunks"
    );

    @Test
    @EnabledIfSystemProperty(named = "run.destructive.flyway.tests", matches = "true")
    @DisplayName("Flyway Fresh Migration: Complete sequential migration from V1 to V11 against empty database")
    void testFreshFlywayMigrationChain() throws Exception {
        String jdbcUrl = setting("TEST_DB_URL");
        String dbUser = setting("TEST_DB_USERNAME");
        String dbPass = setting("TEST_DB_PASSWORD");
        assertSafeDatabaseSettings(jdbcUrl, dbUser);

        // 1. Safety check
        assertTrue(TARGET_DB.contains("test"), "Safety violation: target DB must contain 'test'");
        assertFalse(TARGET_DB.equals("autoparts_erp"), "Safety violation: target DB must never be production/development DB");

        // 2. Clean public schema for a genuine fresh run
        try (Connection conn = DriverManager.getConnection(jdbcUrl, dbUser, dbPass);
             Statement stmt = conn.createStatement()) {

            assertDedicatedTestDatabase(conn);
            stmt.execute("DROP SCHEMA IF EXISTS public CASCADE");
            stmt.execute("CREATE SCHEMA public");
            stmt.execute("GRANT ALL ON SCHEMA public TO \"" + dbUser + "\"");
            stmt.execute("GRANT ALL ON SCHEMA public TO public");
        }

        // 3. Configure and execute Flyway
        Flyway flyway = Flyway.configure()
                .dataSource(jdbcUrl, dbUser, dbPass)
                .locations("classpath:db/migration")
                .baselineOnMigrate(false)
                .cleanDisabled(true)
                .load();

        MigrateResult result = flyway.migrate();
        assertTrue(result.success, "Flyway migration must succeed from V1 through V11");
        assertEquals(11, result.migrationsExecuted,
                "All 11 consolidated migrations must be executed. Count: " + result.migrationsExecuted);

        // 4. Verify all applied migrations have status SUCCESS
        MigrationInfo[] appliedMigrations = flyway.info().applied();
        assertEquals(11, appliedMigrations.length,
                "Exactly 11 migrations must be applied. Found: " + appliedMigrations.length);

        for (MigrationInfo info : appliedMigrations) {
            assertEquals("SUCCESS", info.getState().name(),
                    "Migration " + info.getScript() + " must be in SUCCESS state");
        }

        // 5. Verify tables, constraints, foreign keys, indexes, and V11 seed data
        try (Connection conn = DriverManager.getConnection(jdbcUrl, dbUser, dbPass);
             Statement stmt = conn.createStatement()) {

            java.util.Set<String> actualTables = new java.util.HashSet<>();
            try (ResultSet rs = stmt.executeQuery("""
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
            """)) {
                while (rs.next()) {
                    actualTables.add(rs.getString("table_name"));
                }
            }
            for (String expectedTable : EXPECTED_TABLES) {
                assertTrue(actualTables.contains(expectedTable), "Missing expected table: " + expectedTable);
            }
            assertFalse(actualTables.contains("purchase_items"), "Legacy table purchase_items must not exist");
            assertFalse(actualTables.contains("sales_items"), "Legacy table sales_items must not exist");

            // Verify ai_agent_runs schema
            try (ResultSet rs = stmt.executeQuery("""
                SELECT column_name, is_nullable
                FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'ai_agent_runs'
            """)) {
                boolean hasUserSubject = false;
                boolean hasAttemptCount = false;
                while (rs.next()) {
                    String col = rs.getString("column_name");
                    String nullable = rs.getString("is_nullable");
                    if ("user_subject".equals(col)) {
                        hasUserSubject = true;
                        assertEquals("NO", nullable, "user_subject must be NOT NULL");
                    }
                    if ("attempt_count".equals(col)) {
                        hasAttemptCount = true;
                        assertEquals("NO", nullable, "attempt_count must be NOT NULL");
                    }
                }
                assertTrue(hasUserSubject, "ai_agent_runs must have user_subject column");
                assertTrue(hasAttemptCount, "ai_agent_runs must have attempt_count column");
            }

            // Verify refresh_tokens session metadata columns
            java.util.Set<String> refreshColumns = new java.util.HashSet<>();
            try (ResultSet rs = stmt.executeQuery("""
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'refresh_tokens'
            """)) {
                while (rs.next()) {
                    refreshColumns.add(rs.getString("column_name"));
                }
            }
            assertTrue(refreshColumns.containsAll(java.util.List.of(
                    "token_hash", "token_family", "expires_at", "last_used_at",
                    "revoked_at", "replaced_by_token_hash", "user_agent", "ip_address"
            )), "refresh_tokens must include all session metadata columns");

            // Check constraints verification
            try (ResultSet rs = stmt.executeQuery("""
                SELECT conname FROM pg_constraint
                WHERE conrelid = 'ai_agent_runs'::regclass AND contype = 'c'
            """)) {
                boolean hasStatusCheck = false;
                boolean hasAttemptCheck = false;
                while (rs.next()) {
                    String con = rs.getString(1);
                    if ("chk_ai_agent_runs_status".equals(con)) hasStatusCheck = true;
                    if ("chk_ai_agent_runs_attempt_count".equals(con)) hasAttemptCheck = true;
                }
                assertTrue(hasStatusCheck, "chk_ai_agent_runs_status constraint must exist");
                assertTrue(hasAttemptCheck, "chk_ai_agent_runs_attempt_count constraint must exist");
            }

            // Foreign keys verification
            java.util.Set<String> fkNames = new java.util.HashSet<>();
            try (ResultSet rs = stmt.executeQuery("""
                SELECT conname FROM pg_constraint WHERE contype = 'f'
            """)) {
                while (rs.next()) {
                    fkNames.add(rs.getString(1));
                }
            }
            assertTrue(fkNames.containsAll(java.util.List.of(
                    "fk_products_category",
                    "fk_products_brand",
                    "purchase_products_purchase_id_fkey",
                    "purchase_products_product_id_fkey",
                    "fk_sales_status_code",
                    "fk_sales_payment_status_code"
            )), "Core foreign key constraints must exist");

            // Indexes verification
            try (ResultSet rs = stmt.executeQuery("""
                SELECT indexname FROM pg_indexes
                WHERE schemaname = 'public' AND tablename IN ('ai_agent_runs', 'refresh_tokens')
            """)) {
                java.util.Set<String> indexes = new java.util.HashSet<>();
                while (rs.next()) {
                    indexes.add(rs.getString(1));
                }
                assertTrue(indexes.contains("idx_ai_agent_runs_conversation"));
                assertTrue(indexes.contains("idx_ai_agent_runs_user"));
                assertTrue(indexes.contains("idx_ai_agent_runs_status"));
                assertTrue(indexes.contains("idx_refresh_tokens_family_active"));
            }

            // V11 seed data verification
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM roles", 3, "roles");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM permissions", 70, "permissions");
            assertCountAtLeast(stmt,
                    "SELECT COUNT(*) FROM role_permissions rp JOIN roles r ON r.id = rp.role_id WHERE r.name = 'ADMIN'",
                    70, "ADMIN role_permissions");
            assertCountAtLeast(stmt,
                    "SELECT COUNT(*) FROM role_permissions rp JOIN roles r ON r.id = rp.role_id WHERE r.name = 'MANAGER'",
                    50, "MANAGER role_permissions");
            assertCountAtLeast(stmt,
                    "SELECT COUNT(*) FROM role_permissions rp JOIN roles r ON r.id = rp.role_id WHERE r.name = 'CASHIER'",
                    15, "CASHIER role_permissions");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM units", 9, "units");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM tax_rates", 5, "tax_rates");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM sales_statuses", 4, "sales_statuses");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM sales_payment_statuses", 3, "sales_payment_statuses");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM expense_categories", 6, "expense_categories");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM cash_registers", 1, "cash_registers");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM business_profile_settings", 1, "business_profile_settings");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM invoice_document_settings", 1, "invoice_document_settings");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM financial_year_settings", 1, "financial_year_settings");
            assertCountAtLeast(stmt, "SELECT COUNT(*) FROM audit_retention_settings", 1, "audit_retention_settings");
        }
    }

    private static void assertCountAtLeast(Statement stmt, String sql, int minExpected, String label) throws Exception {
        try (ResultSet rs = stmt.executeQuery(sql)) {
            assertTrue(rs.next(), "Expected count result for " + label);
            int actual = rs.getInt(1);
            assertTrue(actual >= minExpected,
                    "Expected at least " + minExpected + " rows in " + label + ", found " + actual);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "run.destructive.flyway.tests", matches = "true")
    @DisplayName("Flyway Incremental Migration: Database at V1 upgrades cleanly through V11 with data preservation")
    void testIncrementalMigrationFromV1WithDataPreservation() throws Exception {
        String jdbcUrl = setting("TEST_DB_URL");
        String dbUser = setting("TEST_DB_USERNAME");
        String dbPass = setting("TEST_DB_PASSWORD");
        assertSafeDatabaseSettings(jdbcUrl, dbUser);

        // 1. Clean public schema
        try (Connection conn = DriverManager.getConnection(jdbcUrl, dbUser, dbPass);
             Statement stmt = conn.createStatement()) {
            assertDedicatedTestDatabase(conn);
            stmt.execute("DROP SCHEMA IF EXISTS public CASCADE");
            stmt.execute("CREATE SCHEMA public");
            stmt.execute("GRANT ALL ON SCHEMA public TO \"" + dbUser + "\"");
            stmt.execute("GRANT ALL ON SCHEMA public TO public");
        }

        // 2. Migrate only up to V1
        Flyway flywayV1 = Flyway.configure()
                .dataSource(jdbcUrl, dbUser, dbPass)
                .locations("classpath:db/migration")
                .target("1")
                .baselineOnMigrate(false)
                .cleanDisabled(true)
                .load();

        MigrateResult resultV1 = flywayV1.migrate();
        assertTrue(resultV1.success);

        // 3. Insert pre-existing user under V1 schema
        UUID userUuid = UUID.randomUUID();
        try (Connection conn = DriverManager.getConnection(jdbcUrl, dbUser, dbPass);
             Statement stmt = conn.createStatement()) {
            stmt.execute("INSERT INTO users (uuid, username, password_hash, enabled) VALUES ('"
                    + userUuid + "', 'flyway_existing_admin', '$2a$10$placeholderhashplaceholderhashpl', true)");
        }

        // 4. Now run full migration to V11
        Flyway flywayFull = Flyway.configure()
                .dataSource(jdbcUrl, dbUser, dbPass)
                .locations("classpath:db/migration")
                .baselineOnMigrate(false)
                .cleanDisabled(true)
                .load();

        MigrateResult resultFull = flywayFull.migrate();
        assertTrue(resultFull.success, "Upgrade from V1 to V11 must succeed");
        assertEquals(11, flywayFull.info().applied().length);

        // 5. Verify pre-existing user row is preserved
        try (Connection conn = DriverManager.getConnection(jdbcUrl, dbUser, dbPass);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT username, enabled FROM users WHERE uuid = '" + userUuid + "'")) {
            assertTrue(rs.next(), "Pre-existing user row must be preserved");
            assertEquals("flyway_existing_admin", rs.getString("username"));
            assertTrue(rs.getBoolean("enabled"));
        }
    }

}
