package com.autoparts.erp.ai.runtime.rag;

import com.autoparts.erp.ai.security.ErpAiExecutionContext;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PostgresKnowledgeRetrieverTest {
    @Test void blankQueryDoesNotTouchDatabase() {
        var jdbc = mock(NamedParameterJdbcTemplate.class);
        var retriever = new PostgresKnowledgeRetriever(jdbc);
        var context = ErpAiExecutionContext.create(UUID.randomUUID(), "admin", Set.of("ROLE_ADMIN"));
        assertTrue(retriever.retrieve("  ", context, 5).isEmpty());
        verifyNoInteractions(jdbc);
    }

    @Test void retrievalIsLimitedAndUsesApprovedRoleFilteredSql() {
        var jdbc = mock(NamedParameterJdbcTemplate.class);
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.namedparam.SqlParameterSource.class),
                any(org.springframework.jdbc.core.RowMapper.class))).thenReturn(List.of());
        var retriever = new PostgresKnowledgeRetriever(jdbc);
        var context = ErpAiExecutionContext.create(UUID.randomUUID(), "manager", Set.of("ROLE_MANAGER"));
        assertTrue(retriever.retrieve("return policy", context, 100).isEmpty());
        var captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(captor.capture(), any(org.springframework.jdbc.core.namedparam.SqlParameterSource.class),
                any(org.springframework.jdbc.core.RowMapper.class));
        String sql = captor.getValue();
        assertTrue(sql.contains("d.approval_status = 'APPROVED'"));
        assertTrue(sql.contains("d.required_role = 'PUBLIC' OR d.required_role IN (:roles)"));
        assertTrue(sql.contains("LIMIT :limit"));
    }
}
