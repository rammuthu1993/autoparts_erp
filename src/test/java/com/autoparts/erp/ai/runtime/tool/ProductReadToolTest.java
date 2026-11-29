package com.autoparts.erp.ai.runtime.tool;

import com.autoparts.erp.ai.security.ErpAiExecutionContext;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductReadToolTest {
    @Test void rejectsMissingTrustedContextBeforeDatabaseAccess() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProductReadTool tool = new ProductReadTool(jdbc);
        assertThrows(SecurityException.class, () -> tool.execute(Map.of("action", "count"), null));
        verifyNoInteractions(jdbc);
    }

    @Test void rejectsInsufficientRoleBeforeDatabaseAccess() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProductReadTool tool = new ProductReadTool(jdbc);
        var context = ErpAiExecutionContext.create(UUID.randomUUID(), "viewer", Set.of("ROLE_VIEWER"));
        assertThrows(RuntimeException.class, () -> tool.execute(Map.of("action", "count"), context));
        verifyNoInteractions(jdbc);
    }

    @Test void countUsesOnlyActiveProductRows() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject("SELECT COUNT(*) FROM products WHERE active = TRUE", Long.class)).thenReturn(12L);
        ProductReadTool tool = new ProductReadTool(jdbc);
        var context = ErpAiExecutionContext.create(UUID.randomUUID(), "admin", Set.of("ROLE_ADMIN"));
        AiToolResult result = tool.execute(Map.of("action", "count"), context);
        assertTrue(result.successful());
        assertEquals(12L, result.rows().getFirst().get("active_product_count"));
        verify(jdbc).queryForObject("SELECT COUNT(*) FROM products WHERE active = TRUE", Long.class);
    }
}
