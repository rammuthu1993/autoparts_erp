package com.autoparts.erp.ai.query;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import static org.junit.jupiter.api.Assertions.*;

class DynamicBusinessQueryExecutorPermissionTest {
    @Test
    void mapsKnownBusinessTablesToDomainPermissions() {
        assertEquals("PRODUCTS.VIEW", DynamicBusinessQueryExecutor.permissionForTable("products"));
        assertEquals("SALES.VIEW", DynamicBusinessQueryExecutor.permissionForTable("sales_invoices"));
        assertEquals("INVENTORY.VIEW", DynamicBusinessQueryExecutor.permissionForTable("inventory_movements"));
    }

    @Test
    void unknownTablesFailClosed() {
        assertThrows(AccessDeniedException.class,
                () -> DynamicBusinessQueryExecutor.permissionForTable("unclassified_business_table"));
    }
}
