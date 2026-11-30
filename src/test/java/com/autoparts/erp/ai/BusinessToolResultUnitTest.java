package com.autoparts.erp.ai;

import com.autoparts.erp.ai.business.BusinessOperation;
import com.autoparts.erp.ai.business.BusinessToolResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BusinessToolResultUnitTest {

    @Test
    void defensivelyCopiesRowsAndPreservesNullDatabaseValues() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("item", "Brake Pad");
        row.put("discount", null);
        List<Map<String, Object>> rows = new ArrayList<>(List.of(row));

        var result = new BusinessToolResult(
                BusinessOperation.PRODUCT_SEARCH, " Product results ", rows
        );

        row.put("item", "Changed");
        rows.clear();

        assertEquals("Product results", result.description());
        assertEquals(1, result.rows().size());
        assertEquals("Brake Pad", result.rows().getFirst().get("item"));
        assertTrue(result.rows().getFirst().containsKey("discount"));
        assertNull(result.rows().getFirst().get("discount"));
        assertThrows(UnsupportedOperationException.class,
                () -> result.rows().getFirst().put("new", "value"));
    }

    @Test
    void normalizesNullRowsToEmptyList() {
        var result = new BusinessToolResult(BusinessOperation.PRODUCT_COUNT, null, null);
        assertEquals("", result.description());
        assertTrue(result.rows().isEmpty());
    }
}
