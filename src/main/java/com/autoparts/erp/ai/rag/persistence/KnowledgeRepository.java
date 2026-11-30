package com.autoparts.erp.ai.rag.persistence;

import com.autoparts.erp.ai.rag.application.KnowledgeChunker;
import com.autoparts.erp.ai.rag.domain.KnowledgeChunk;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Repository
public class KnowledgeRepository {

    private final NamedParameterJdbcTemplate writeJdbc;
    private final NamedParameterJdbcTemplate readJdbc;

    public KnowledgeRepository(
            @Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate writeJdbc,
            @Qualifier("aiToolNamedParameterJdbcTemplate") NamedParameterJdbcTemplate readJdbc
    ) {
        this.writeJdbc = Objects.requireNonNull(writeJdbc);
        this.readJdbc = Objects.requireNonNull(readJdbc);
    }

    @Transactional
    public UUID createPendingDocument(
            String code,
            String title,
            String type,
            String format,
            int version,
            String requiredRole,
            String fileName,
            String hash,
            long size,
            String createdBy,
            List<KnowledgeChunker.Chunk> chunks
    ) {
        String normalizedCode = required(code, "documentCode");
        List<KnowledgeChunker.Chunk> safeChunks = chunks == null ? List.of() : List.copyOf(chunks);
        if (safeChunks.isEmpty()) {
            throw new IllegalArgumentException("At least one knowledge chunk is required");
        }

        // Serialize version allocation for this document code within PostgreSQL.
        writeJdbc.getJdbcTemplate().execute(
                "SELECT pg_advisory_xact_lock(hashtext(?))",
                (org.springframework.jdbc.core.PreparedStatementCallback<Void>) statement -> {
                    statement.setString(1, normalizedCode);
                    statement.execute();
                    return null;
                }
        );

        Integer nextVersion = writeJdbc.queryForObject(
                """
                SELECT COALESCE(MAX(version), 0) + 1
                FROM knowledge_documents
                WHERE document_code = :code
                """,
                new MapSqlParameterSource("code", normalizedCode),
                Integer.class
        );

        UUID documentId = UUID.randomUUID();
        MapSqlParameterSource documentParams = new MapSqlParameterSource()
                .addValue("id", documentId)
                .addValue("code", normalizedCode)
                .addValue("title", required(title, "title"))
                .addValue("type", required(type, "documentType"))
                .addValue("format", required(format, "contentFormat"))
                .addValue("version", nextVersion == null ? Math.max(1, version) : nextVersion)
                .addValue("role", required(requiredRole, "requiredRole"))
                .addValue("file", required(fileName, "fileName"))
                .addValue("hash", required(hash, "fileHash"))
                .addValue("size", size)
                .addValue("user", required(createdBy, "createdBy"));

        writeJdbc.update(
                """
                INSERT INTO knowledge_documents
                    (id, document_code, title, document_type, content_format, version,
                     required_role, active, file_name, file_hash_sha256, file_size_bytes,
                     created_by, approval_status)
                VALUES
                    (:id, :code, :title, :type, :format, :version, :role, FALSE,
                     :file, :hash, :size, :user, 'PENDING_APPROVAL')
                """,
                documentParams
        );

        int index = 0;
        for (KnowledgeChunker.Chunk chunk : safeChunks) {
            writeJdbc.update(
                    """
                    INSERT INTO knowledge_chunks
                        (document_id, chunk_index, section_title, chunk_text,
                         token_count, chunk_hash_sha256, active)
                    VALUES
                        (:doc, :idx, :section, :content, :tokens, :hash, FALSE)
                    """,
                    new MapSqlParameterSource()
                            .addValue("doc", documentId)
                            .addValue("idx", index++)
                            .addValue("section", chunk.sectionTitle())
                            .addValue("content", chunk.content())
                            .addValue("tokens", chunk.tokenCount())
                            .addValue("hash", sha256(chunk.content()))
            );
        }

        return documentId;
    }

    @Transactional
    public void approve(UUID id, String approver) {
        Objects.requireNonNull(id, "document id must not be null");
        String actor = required(approver, "approver");

        // Lock the target row so two approvals cannot race on the same document.
        List<String> codes = writeJdbc.query(
                """
                SELECT document_code
                FROM knowledge_documents
                WHERE id = :id AND approval_status = 'PENDING_APPROVAL'
                FOR UPDATE
                """,
                new MapSqlParameterSource("id", id),
                (rs, rowNum) -> rs.getString("document_code")
        );
        if (codes.isEmpty()) {
            throw new IllegalArgumentException("Pending knowledge document was not found");
        }

        String code = codes.getFirst();
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("code", code)
                .addValue("user", actor);

        // Only one version of a document code can be active at a time.
        writeJdbc.update(
                """
                UPDATE knowledge_documents
                SET active = FALSE, updated_at = CURRENT_TIMESTAMP
                WHERE document_code = :code AND active = TRUE
                """,
                params
        );
        writeJdbc.update(
                """
                UPDATE knowledge_chunks
                SET active = FALSE
                WHERE document_id IN (
                    SELECT id FROM knowledge_documents WHERE document_code = :code
                )
                """,
                params
        );
        int updated = writeJdbc.update(
                """
                UPDATE knowledge_documents
                SET active = TRUE,
                    approval_status = 'APPROVED',
                    approved_by = :user,
                    approved_at = CURRENT_TIMESTAMP,
                    effective_from = COALESCE(effective_from, CURRENT_TIMESTAMP),
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND approval_status = 'PENDING_APPROVAL'
                """,
                params
        );
        if (updated != 1) {
            throw new IllegalStateException("Knowledge document approval did not update exactly one row");
        }

        writeJdbc.update(
                "UPDATE knowledge_chunks SET active = TRUE WHERE document_id = :id",
                params
        );
    }

    @Transactional(readOnly = true)
    public List<KnowledgeChunk> search(String query, List<String> roles, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        String normalizedQuery = query.strip();
        if (normalizedQuery.length() > 2_000) {
            normalizedQuery = normalizedQuery.substring(0, 2_000);
        }

        List<String> safeRoles = roles == null
                ? List.of()
                : roles.stream()
                        .filter(Objects::nonNull)
                        .map(String::strip)
                        .filter(role -> role.matches("ROLE_[A-Z0-9_]+"))
                        .distinct()
                        .toList();

        int safeLimit = Math.max(1, Math.min(limit, 8));
        return readJdbc.query(
                """
                SELECT c.id,
                       d.id AS document_id,
                       d.document_code,
                       d.title,
                       d.version,
                       c.section_title,
                       c.chunk_text,
                       c.token_count,
                       ts_rank_cd(
                           c.chunk_vector,
                           websearch_to_tsquery('english', :query)
                       ) AS rank
                FROM knowledge_chunks c
                JOIN knowledge_documents d ON d.id = c.document_id
                WHERE c.active = TRUE
                  AND d.active = TRUE
                  AND d.approval_status = 'APPROVED'
                  AND (d.effective_from IS NULL OR d.effective_from <= CURRENT_TIMESTAMP)
                  AND (d.effective_until IS NULL OR d.effective_until > CURRENT_TIMESTAMP)
                  AND (
                      d.required_role = 'PUBLIC'
                      OR d.required_role IN (:roles)
                  )
                  AND c.chunk_vector @@ websearch_to_tsquery('english', :query)
                ORDER BY rank DESC, d.updated_at DESC, c.chunk_index ASC, c.id ASC
                LIMIT :limit
                """,
                new MapSqlParameterSource()
                        .addValue("query", normalizedQuery)
                        .addValue("roles", safeRoles.isEmpty() ? List.of("__NO_ROLE__") : safeRoles)
                        .addValue("limit", safeLimit),
                (rs, rowNum) -> new KnowledgeChunk(
                        rs.getLong("id"),
                        rs.getObject("document_id", UUID.class),
                        rs.getString("document_code"),
                        rs.getString("title"),
                        rs.getInt("version"),
                        rs.getString("section_title"),
                        rs.getString("chunk_text"),
                        rs.getInt("token_count"),
                        rs.getDouble("rank")
                )
        );
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.strip();
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(value.getBytes(StandardCharsets.UTF_8))
            );
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", exception);
        }
    }
}
