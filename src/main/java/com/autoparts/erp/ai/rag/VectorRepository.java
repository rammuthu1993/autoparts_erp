package com.autoparts.erp.ai.rag;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Retrieves authorized, approved knowledge chunks from PostgreSQL
 * using full-text search and role-based access filtering.
 */
@Repository
public class VectorRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public VectorRepository(@Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<KnowledgeChunkRecord> search(String query, Set<String> roles, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        int safeLimit = Math.max(1, Math.min(limit, 20));
        List<String> roleList = (roles == null || roles.isEmpty())
                ? List.of("PUBLIC")
                : roles.stream().toList();

        return jdbc.query(
                """
                SELECT c.id,
                       c.document_id,
                       d.document_code,
                       d.title,
                       d.version,
                       c.section_title,
                       c.chunk_text,
                       c.page_number,
                       ts_rank_cd(c.chunk_vector, websearch_to_tsquery('english', :query)) AS rank
                FROM knowledge_chunks c
                JOIN knowledge_documents d ON d.id = c.document_id
                WHERE c.active = TRUE
                  AND d.active = TRUE
                  AND d.approval_status = 'APPROVED'
                  AND (d.effective_from IS NULL OR d.effective_from <= CURRENT_TIMESTAMP)
                  AND (d.effective_until IS NULL OR d.effective_until > CURRENT_TIMESTAMP)
                  AND (d.required_role = 'PUBLIC' OR d.required_role IN (:roles))
                  AND c.chunk_vector @@ websearch_to_tsquery('english', :query)
                ORDER BY rank DESC, d.updated_at DESC, c.chunk_index ASC, c.id ASC
                LIMIT :limit
                """,
                new MapSqlParameterSource()
                        .addValue("query", query.strip())
                        .addValue("roles", roleList)
                        .addValue("limit", safeLimit),
                (rs, rowNum) -> {
                    int page = rs.getInt("page_number");
                    Integer pageNumber = rs.wasNull() ? null : page;
                    return new KnowledgeChunkRecord(
                            rs.getLong("id"),
                            rs.getObject("document_id", UUID.class),
                            rs.getString("document_code"),
                            rs.getString("title"),
                            rs.getInt("version"),
                            rs.getString("section_title"),
                            rs.getString("chunk_text"),
                            pageNumber
                    );
                }
        );
    }

    public record KnowledgeChunkRecord(
            long chunkId,
            UUID documentId,
            String documentCode,
            String title,
            int version,
            String sectionTitle,
            String content,
            Integer pageNumber
    ) {
    }
}
