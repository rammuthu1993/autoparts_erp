package com.autoparts.erp.ai.repository;

import com.autoparts.erp.ai.model.Citation;
import com.autoparts.erp.ai.model.MessageRecord;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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
 * PostgreSQL JDBC repository for AI conversation messages, citations, and feedback.
 */
@Repository
public class MessageRepository {

    private static final Logger log = LoggerFactory.getLogger(MessageRepository.class);
    private static final TypeReference<List<Citation>> CITATION_LIST_TYPE = new TypeReference<>() {};

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public MessageRepository(NamedParameterJdbcTemplate jdbc) {
        this(jdbc, new ObjectMapper());
    }

    @Autowired
    public MessageRepository(
            @Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc,
            ObjectMapper objectMapper
    ) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    @Transactional
    public void saveMessage(UUID conversationId, String role, String content) {
        saveMessage(conversationId, role, content, List.of());
    }

    @Transactional
    public void saveMessage(UUID conversationId, String role, String content, List<Citation> citations) {
        String citationsJson = serializeCitations(citations);
        int inserted = jdbc.update(
                """
                WITH active_conv AS (
                    UPDATE ai_conversations
                    SET updated_at = CURRENT_TIMESTAMP
                    WHERE id = :id AND active = TRUE
                    RETURNING id
                )
                INSERT INTO ai_messages (conversation_id, role, content, citations)
                SELECT active_conv.id, :role, :content, CAST(:citations AS jsonb)
                FROM active_conv
                """,
                new MapSqlParameterSource()
                        .addValue("id", conversationId)
                        .addValue("role", role)
                        .addValue("content", content)
                        .addValue("citations", citationsJson)
        );
        if (inserted != 1) {
            throw new IllegalStateException("Conversation is unavailable.");
        }
    }

    @Transactional
    public int updateFeedback(UUID conversationId, long messageId, String owner, String feedback) {
        return jdbc.update(
                """
                UPDATE ai_messages m
                SET feedback = :feedback
                FROM ai_conversations c
                WHERE m.conversation_id = c.id
                  AND m.id = :messageId
                  AND m.conversation_id = :conversationId
                  AND c.user_subject = :owner
                  AND c.active = TRUE
                """,
                new MapSqlParameterSource()
                        .addValue("conversationId", conversationId)
                        .addValue("messageId", messageId)
                        .addValue("owner", owner)
                        .addValue("feedback", feedback)
        );
    }

    @Transactional(readOnly = true)
    public List<MessageRecord> findMessages(UUID conversationId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        List<MessageRecord> desc = jdbc.query(
                """
                SELECT id, role, content, created_at, citations::text AS citations_json, feedback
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
                            odt != null ? odt.toInstant() : Instant.now(),
                            deserializeCitations(rs.getString("citations_json")),
                            rs.getString("feedback")
                    );
                }
        );
        Collections.reverse(desc);
        return desc;
    }

    private String serializeCitations(List<Citation> citations) {
        if (citations == null || citations.isEmpty()) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(citations);
        } catch (Exception ex) {
            log.warn("Failed to serialize message citations: {}", ex.getMessage());
            return "[]";
        }
    }

    private List<Citation> deserializeCitations(String json) {
        if (json == null || json.isBlank() || "[]".equals(json.trim())) {
            return List.of();
        }
        try {
            List<Citation> parsed = objectMapper.readValue(json, CITATION_LIST_TYPE);
            return parsed != null ? parsed : List.of();
        } catch (Exception ex) {
            log.warn("Failed to deserialize message citations: {}", ex.getMessage());
            return List.of();
        }
    }
}
