package com.autoparts.erp.ai.runtime.rag;

import com.autoparts.erp.ai.security.ErpAiExecutionContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.util.List;

/** Approval-, effective-date- and role-filtered PostgreSQL full-text retrieval. */
@Repository
public class PostgresKnowledgeRetriever {
    private static final String SQL = """
        SELECT d.id, d.document_code, d.title, d.version, c.section_title, c.chunk_text,
               ts_rank_cd(c.chunk_vector, websearch_to_tsquery('english', :query)) AS rank
          FROM knowledge_chunks c
          JOIN knowledge_documents d ON d.id = c.document_id
         WHERE c.active = TRUE
           AND d.active = TRUE
           AND d.approval_status = 'APPROVED'
           AND (d.effective_from IS NULL OR d.effective_from <= :now)
           AND (d.effective_until IS NULL OR d.effective_until > :now)
           AND (d.required_role = 'PUBLIC' OR d.required_role IN (:roles))
           AND c.chunk_vector @@ websearch_to_tsquery('english', :query)
         ORDER BY rank DESC, d.updated_at DESC
         LIMIT :limit
        """;

    private final NamedParameterJdbcTemplate jdbc;

    public PostgresKnowledgeRetriever(@Qualifier("aiToolNamedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<KnowledgeEvidence> retrieve(String query, ErpAiExecutionContext context, int limit) {
        if (query == null || query.isBlank()) return List.of();
        int safeLimit = Math.max(1, Math.min(limit, 8));
        var params = new MapSqlParameterSource()
                .addValue("query", query.trim())
                .addValue("now", Instant.now())
                .addValue("roles", allowedRoles(context))
                .addValue("limit", safeLimit);
        return jdbc.query(SQL, params, (rs, row) -> new KnowledgeEvidence(
                rs.getObject("id", java.util.UUID.class), rs.getString("document_code"),
                rs.getString("title"), rs.getInt("version"), rs.getString("section_title"),
                rs.getString("chunk_text"), rs.getDouble("rank")));
    }

    private List<String> allowedRoles(ErpAiExecutionContext context) {
        if (context == null || context.authorities().isEmpty()) return List.of("__NO_ROLE__");
        java.util.LinkedHashSet<String> roles = new java.util.LinkedHashSet<>();
        for (String authority : context.authorities()) {
            if (authority == null || authority.isBlank()) continue;
            roles.add(authority);
            roles.add(authority.startsWith("ROLE_") ? authority.substring(5) : "ROLE_" + authority);
        }
        return roles.isEmpty() ? List.of("__NO_ROLE__") : List.copyOf(roles);
    }
}
