package com.autoparts.erp.ai.persistence;

import com.autoparts.erp.ai.dto.AiConversationResponse;
import com.autoparts.erp.ai.dto.AiMessageResponse;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * PostgreSQL JDBC implementation of {@link ConversationRepository}.
 *
 * <p>Dynamic SQL fragments are selected from fixed allowlists. User-supplied
 * values are always passed as bind parameters.</p>
 */
@Repository
public class JdbcConversationRepository implements ConversationRepository {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_MESSAGE_HISTORY = 40;
    private static final int MAX_TITLE_LENGTH = 200;

    private static final String DEFAULT_SORT_COLUMN = "updated_at";

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "updatedAt", "updated_at",
            "createdAt", "created_at",
            "title", "title"
    );

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcConversationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
    }

    @Override
    public void create(UUID id, String owner, String title) {
        Objects.requireNonNull(id, "conversation id must not be null");
        String safeOwner = requireText(owner, "owner");
        String safeTitle = normalizeTitle(title);

        String sql = """
                INSERT INTO ai_conversations (
                    id,
                    user_subject,
                    title
                )
                VALUES (
                    :id,
                    :owner,
                    :title
                )
                """;

        jdbc.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("owner", safeOwner)
                        .addValue("title", safeTitle)
        );
    }

    /**
     * Explicit override retained for existing integration tests and callers.
     */
    @Override
    public void createConversation(UUID id, String owner, String title) {
        create(id, owner, title);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean exists(UUID id, String owner) {
        Objects.requireNonNull(id, "conversation id must not be null");
        String safeOwner = requireText(owner, "owner");

        String sql = """
                SELECT EXISTS (
                    SELECT 1
                    FROM ai_conversations
                    WHERE id = :id
                      AND user_subject = :owner
                      AND active = TRUE
                )
                """;

        Boolean result = jdbc.queryForObject(
                sql,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("owner", safeOwner),
                Boolean.class
        );

        return Boolean.TRUE.equals(result);
    }

    /**
     * Updates the active parent row and inserts the message in one PostgreSQL
     * statement. This serializes message insertion against a concurrent archive.
     */
    @Override
    @Transactional
    public void saveMessage(UUID id, String role, String content) {
        Objects.requireNonNull(id, "conversation id must not be null");
        String safeRole = requireText(role, "role");
        String safeContent = Objects.requireNonNull(content, "content must not be null");

        String sql = """
                WITH active_conversation AS (
                    UPDATE ai_conversations
                    SET updated_at = CURRENT_TIMESTAMP
                    WHERE id = :id
                      AND active = TRUE
                    RETURNING id
                )
                INSERT INTO ai_messages (
                    conversation_id,
                    role,
                    content
                )
                SELECT
                    active_conversation.id,
                    :role,
                    :content
                FROM active_conversation
                """;

        int inserted = jdbc.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("role", safeRole)
                        .addValue("content", safeContent)
        );

        if (inserted != 1) {
            throw new IllegalStateException(
                    "Cannot save a message because the conversation is unavailable."
            );
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> recentMessages(UUID id, int limit) {
        Objects.requireNonNull(id, "conversation id must not be null");

        int safeLimit = limit <= 0 ? 1 : Math.min(limit, MAX_MESSAGE_HISTORY);

        String sql = """
                SELECT recent.role, recent.content
                FROM (
                    SELECT
                        m.role,
                        m.content,
                        m.created_at,
                        m.id
                    FROM ai_messages m
                    INNER JOIN ai_conversations c
                        ON c.id = m.conversation_id
                    WHERE m.conversation_id = :id
                      AND c.active = TRUE
                    ORDER BY m.created_at DESC, m.id DESC
                    LIMIT :limit
                ) recent
                ORDER BY recent.created_at ASC, recent.id ASC
                """;

        return jdbc.queryForList(
                sql,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("limit", safeLimit)
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<AiConversationResponse> conversations(
            String owner,
            int offset,
            int limit,
            String sortBy,
            String sortDir
    ) {
        String safeOwner = requireText(owner, "owner");

        int safeOffset = Math.max(0, offset);
        int safeLimit = limit <= 0
                ? DEFAULT_PAGE_SIZE
                : Math.min(limit, MAX_PAGE_SIZE);

        String sortColumn = SORT_COLUMNS.getOrDefault(
                sortBy,
                DEFAULT_SORT_COLUMN
        );

        String direction = "asc".equalsIgnoreCase(sortDir) ? "ASC" : "DESC";

        String sql = """
                SELECT
                    id,
                    title,
                    created_at,
                    updated_at
                FROM ai_conversations
                WHERE user_subject = :owner
                  AND active = TRUE
                ORDER BY %s %s, id DESC
                LIMIT :limit
                OFFSET :offset
                """.formatted(sortColumn, direction);

        return jdbc.query(
                sql,
                new MapSqlParameterSource()
                        .addValue("owner", safeOwner)
                        .addValue("limit", safeLimit)
                        .addValue("offset", safeOffset),
                (rs, rowNum) -> new AiConversationResponse(
                        rs.getObject("id", UUID.class),
                        rs.getString("title"),
                        rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("updated_at", OffsetDateTime.class)
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public long countConversations(String owner) {
        String safeOwner = requireText(owner, "owner");

        String sql = """
                SELECT COUNT(*)
                FROM ai_conversations
                WHERE user_subject = :owner
                  AND active = TRUE
                """;

        Long count = jdbc.queryForObject(
                sql,
                new MapSqlParameterSource().addValue("owner", safeOwner),
                Long.class
        );

        return count == null ? 0L : count;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AiMessageResponse> messages(UUID id) {
        Objects.requireNonNull(id, "conversation id must not be null");

        String sql = """
                SELECT
                    m.id,
                    m.role,
                    m.content,
                    m.created_at
                FROM ai_messages m
                INNER JOIN ai_conversations c
                    ON c.id = m.conversation_id
                WHERE m.conversation_id = :id
                  AND c.active = TRUE
                ORDER BY m.created_at ASC, m.id ASC
                """;

        return jdbc.query(
                sql,
                new MapSqlParameterSource().addValue("id", id),
                (rs, rowNum) -> new AiMessageResponse(
                        rs.getLong("id"),
                        rs.getString("role"),
                        rs.getString("content"),
                        rs.getObject("created_at", OffsetDateTime.class)
                )
        );
    }

    @Override
    @Transactional
    public int rename(UUID id, String owner, String title) {
        Objects.requireNonNull(id, "conversation id must not be null");
        String safeOwner = requireText(owner, "owner");
        String safeTitle = normalizeTitle(title);

        String sql = """
                UPDATE ai_conversations
                SET
                    title = :title,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                  AND user_subject = :owner
                  AND active = TRUE
                """;

        return jdbc.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("owner", safeOwner)
                        .addValue("title", safeTitle)
        );
    }

    @Override
    @Transactional
    public int archive(UUID id, String owner) {
        Objects.requireNonNull(id, "conversation id must not be null");
        String safeOwner = requireText(owner, "owner");

        String sql = """
                UPDATE ai_conversations
                SET
                    active = FALSE,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                  AND user_subject = :owner
                  AND active = TRUE
                """;

        return jdbc.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("owner", safeOwner)
        );
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.strip();
    }

    private static String normalizeTitle(String title) {
        String normalized = requireText(title, "title");
        if (normalized.length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException(
                    "title must not exceed " + MAX_TITLE_LENGTH + " characters"
            );
        }
        return normalized;
    }
}
