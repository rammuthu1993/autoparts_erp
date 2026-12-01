package com.autoparts.erp.ai.repository;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * PostgreSQL JDBC repository for AI conversation messages.
 */
@Repository
public class MessageRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public MessageRepository(@Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void saveMessage(UUID conversationId, String role, String content) {
        int inserted = jdbc.update(
                """
                WITH active_conv AS (
                    UPDATE ai_conversations
                    SET updated_at = CURRENT_TIMESTAMP
                    WHERE id = :id AND active = TRUE
                    RETURNING id
                )
                INSERT INTO ai_messages (conversation_id, role, content)
                SELECT active_conv.id, :role, :content
                FROM active_conv
                """,
                new MapSqlParameterSource()
                        .addValue("id", conversationId)
                        .addValue("role", role)
                        .addValue("content", content)
        );
        if (inserted != 1) {
            throw new IllegalStateException("Conversation is unavailable.");
        }
    }

    @Transactional(readOnly = true)
    public List<MessageRecord> findMessages(UUID conversationId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        List<MessageRecord> desc = jdbc.query(
                """
                SELECT id, role, content, created_at
                FROM ai_messages
                WHERE conversation_id = :id
                ORDER BY created_at DESC, id DESC
                LIMIT :limit
                """,
                new MapSqlParameterSource()
                        .addValue("id", conversationId)
                        .addValue("limit", safeLimit),
                (rs, rowNum) -> {
                    OffsetDateTime odt = rs.getObject("created_at", OffsetDateTime.class);
                    return new MessageRecord(
                            rs.getLong("id"),
                            rs.getString("role"),
                            rs.getString("content"),
                            odt != null ? odt.toInstant() : Instant.now()
                    );
                }
        );
        Collections.reverse(desc);
        return desc;
    }

    public record MessageRecord(long id, String role, String content, Instant createdAt) {
    }
}
