package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.model.ConversationState;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persists and restores structured conversation memory in {@code ai_conversation_memory}
 * with user ownership isolation and TTL expiration.
 */
@Service
public class ConversationMemoryService {

    private static final Logger log = LoggerFactory.getLogger(ConversationMemoryService.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final Duration retentionTtl;
    private final ConcurrentHashMap<String, ConversationState> cache = new ConcurrentHashMap<>();

    public ConversationMemoryService(ObjectMapper objectMapper) {
        this(null, objectMapper, Duration.ofDays(30));
    }

    @Autowired
    public ConversationMemoryService(
            @Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc,
            ObjectMapper objectMapper,
            @Value("${app.ai.memory.retention-ttl:30d}") Duration retentionTtl
    ) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.retentionTtl = retentionTtl != null ? retentionTtl : Duration.ofDays(30);
    }

    public ConversationState load(UUID conversationId, String owner) {
        if (conversationId == null || owner == null || owner.isBlank()) {
            return ConversationState.empty();
        }
        String key = cacheKey(owner, conversationId);
        ConversationState cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        if (jdbc == null) {
            return ConversationState.empty();
        }
        try {
            List<String> rows = jdbc.query(
                    """
                    SELECT memory_state::text AS state_json
                    FROM ai_conversation_memory
                    WHERE conversation_id = :conversationId
                      AND user_subject = :owner
                      AND expires_at > CURRENT_TIMESTAMP
                    """,
                    new MapSqlParameterSource()
                            .addValue("conversationId", conversationId)
                            .addValue("owner", owner),
                    (rs, rowNum) -> rs.getString("state_json")
            );
            if (rows.isEmpty() || rows.get(0) == null || rows.get(0).isBlank()) {
                return ConversationState.empty();
            }
            ConversationState restored = objectMapper.readValue(rows.get(0), ConversationState.class);
            if (restored != null) {
                cache.put(key, restored);
                return restored;
            }
        } catch (Exception ex) {
            log.warn("Failed to restore conversation memory for {}: {}", conversationId, ex.getMessage());
        }
        return ConversationState.empty();
    }

    public void save(UUID conversationId, String owner, ConversationState state) {
        if (conversationId == null || owner == null || owner.isBlank() || state == null) {
            return;
        }
        cache.put(cacheKey(owner, conversationId), state);
        if (jdbc == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(state);
            OffsetDateTime expiresAt = OffsetDateTime.ofInstant(Instant.now().plus(retentionTtl), ZoneOffset.UTC);
            String summaryText = buildSummaryText(state);
            jdbc.update(
                    """
                    INSERT INTO ai_conversation_memory (
                        conversation_id, user_subject, memory_state, summary_text, expires_at
                    ) VALUES (
                        :conversationId, :owner, CAST(:memoryState AS jsonb), :summaryText, :expiresAt
                    )
                    ON CONFLICT (conversation_id) DO UPDATE SET
                        memory_state = CAST(:memoryState AS jsonb),
                        summary_text = :summaryText,
                        updated_at = CURRENT_TIMESTAMP,
                        expires_at = :expiresAt
                    WHERE ai_conversation_memory.user_subject = :owner
                    """,
                    new MapSqlParameterSource()
                            .addValue("conversationId", conversationId)
                            .addValue("owner", owner)
                            .addValue("memoryState", json)
                            .addValue("summaryText", summaryText)
                            .addValue("expiresAt", expiresAt)
            );
        } catch (Exception ex) {
            log.warn("Failed to persist conversation memory for {}: {}", conversationId, ex.getMessage());
        }
    }

    public void evict(UUID conversationId, String owner) {
        if (conversationId == null) {
            return;
        }
        if (owner != null && !owner.isBlank()) {
            cache.remove(cacheKey(owner, conversationId));
        }
        if (jdbc != null && owner != null && !owner.isBlank()) {
            jdbc.update(
                    "DELETE FROM ai_conversation_memory WHERE conversation_id = :conversationId AND user_subject = :owner",
                    new MapSqlParameterSource().addValue("conversationId", conversationId).addValue("owner", owner)
            );
        }
    }

    private static String cacheKey(String owner, UUID conversationId) {
        return owner + ":" + conversationId;
    }

    private static String buildSummaryText(ConversationState state) {
        StringBuilder sb = new StringBuilder();
        if (state.lastDomain() != null) {
            sb.append("Domain: ").append(state.lastDomain());
        }
        if (state.lastToolName() != null) {
            if (!sb.isEmpty()) sb.append(" | ");
            sb.append("Tool: ").append(state.lastToolName());
        }
        if (state.lastEntityTokens() != null && !state.lastEntityTokens().isEmpty()) {
            if (!sb.isEmpty()) sb.append(" | ");
            sb.append("Entities: ").append(String.join(", ", state.lastEntityTokens()));
        }
        return sb.toString();
    }
}
