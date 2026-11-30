package com.autoparts.erp.ai.query;

import com.autoparts.erp.ai.metadata.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DynamicBusinessSqlCompilerTest {

    private final DynamicBusinessSqlCompiler compiler = new DynamicBusinessSqlCompiler();

    private BusinessSchemaSnapshot schema() {
        return new BusinessSchemaSnapshot("autoparts_erp", "public", Instant.now(),
                List.of(
                        new BusinessSchemaTable("public", "sales", "Sales",
                                List.of(new BusinessSchemaColumn("id", "bigint", false, ""),
                                        new BusinessSchemaColumn("customer_id", "bigint", true, ""),
                                        new BusinessSchemaColumn("total_amount", "numeric", false, ""),
                                        new BusinessSchemaColumn("created_at", "timestamp", false, ""))),
                        new BusinessSchemaTable("public", "customers", "Customers",
                                List.of(new BusinessSchemaColumn("id", "bigint", false, ""),
                                        new BusinessSchemaColumn("name", "varchar", false, "")))
                ),
                List.of(new BusinessSchemaRelationship("sales", "customer_id", "customers", "id")));
    }

    @Test
    void compilesParameterizedAggregateJoinAndDateFilter() {
        DynamicBusinessQueryPlan plan = new DynamicBusinessQueryPlan(
                "sales_by_customer",
                List.of("sales", "customers"),
                List.of(new DynamicBusinessQueryPlan.SelectedField(
                        "customers.name", "NONE", "customer"),
                        new DynamicBusinessQueryPlan.SelectedField(
                                "sales.total_amount", "SUM", "revenue")),
                List.of(new DynamicBusinessQueryPlan.Filter(
                        "sales.created_at", ">=", "2026-11-01")),
                List.of("customers.name"),
                List.of(new DynamicBusinessQueryPlan.Sort("sales.total_amount", "DESC")),
                25, "");

        var compiled = compiler.compile(plan, schema());

        assertTrue(compiled.sql().contains("JOIN"));
        assertTrue(compiled.sql().contains("SUM("));
        assertTrue(compiled.sql().contains("GROUP BY"));
        assertTrue(compiled.sql().contains("LIMIT 25"));
        assertFalse(compiled.sql().contains("2026-11-01"));
        assertEquals("2026-11-01", compiled.parameters().getValue("filter_0"));
    }

    @Test
    void userValuesNeverBecomeSqlFragments() {
        String malicious = "'; DROP TABLE products; --";
        DynamicBusinessQueryPlan plan = new DynamicBusinessQueryPlan(
                "search", List.of("customers"),
                List.of(new DynamicBusinessQueryPlan.SelectedField("customers.name", "NONE", "")),
                List.of(new DynamicBusinessQueryPlan.Filter("customers.name", "ILIKE", malicious)),
                List.of(), List.of(), 10, "");

        var compiled = compiler.compile(plan, schema());

        assertFalse(compiled.sql().contains("DROP TABLE"));
        assertEquals(malicious, compiled.parameters().getValue("filter_0"));
    }

    @Test
    void rejectsUnselectedOrUnknownColumns() {
        DynamicBusinessQueryPlan plan = new DynamicBusinessQueryPlan(
                "bad", List.of("customers"),
                List.of(new DynamicBusinessQueryPlan.SelectedField("sales.total_amount", "SUM", "")),
                List.of(), List.of(), List.of(), 10, "");

        assertThrows(IllegalArgumentException.class, () -> compiler.compile(plan, schema()));
    }

    @Test
    void rejectsUnknownOperators() {
        DynamicBusinessQueryPlan plan = new DynamicBusinessQueryPlan(
                "bad", List.of("customers"),
                List.of(new DynamicBusinessQueryPlan.SelectedField("customers.name", "NONE", "")),
                List.of(new DynamicBusinessQueryPlan.Filter("customers.name", "OR 1=1", "x")),
                List.of(), List.of(), 10, "");

        assertThrows(IllegalArgumentException.class, () -> compiler.compile(plan, schema()));
    }
}
