package com.autoparts.erp.ai.repository;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PostgreSQL JDBC repository for AI conversation metadata and ownership.
 */
@Repository
public class ConversationRepository {

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "updatedAt", "updated_at",
            "createdAt", "created_at",
            "title", "title"
    );

    private final NamedParameterJdbcTemplate jdbc;

    public ConversationRepository(@Qualifier("namedParameterJdbcTemplate") NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void create(UUID id, String owner, String title) {
        String safeTitle = normalizeTitle(title);
        jdbc.update(
                """
                INSERT INTO ai_conversations (id, user_subject, title)
                VALUES (:id, :owner, :title)
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("owner", owner)
                        .addValue("title", safeTitle)
        );
    }

    @Transactional(readOnly = true)
    public boolean exists(UUID id, String owner) {
        if (id == null || owner == null || owner.isBlank()) {
            return false;
        }
        Boolean found = jdbc.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1 FROM ai_conversations
                    WHERE id = :id AND user_subject = :owner AND active = TRUE
                )
                """,
                new MapSqlParameterSource().addValue("id", id).addValue("owner", owner),
                Boolean.class
        );
        return Boolean.TRUE.equals(found);
    }

    @Transactional(readOnly = true)
    public List<ConversationRecord> list(String owner, int page, int size, String sortBy, String sortDir) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        String column = SORT_COLUMNS.getOrDefault(sortBy, "updated_at");
        String direction = "asc".equalsIgnoreCase(sortDir) ? "ASC" : "DESC";

        String sql = """
                SELECT id, title, created_at, updated_at
                FROM ai_conversations
                WHERE user_subject = :owner AND active = TRUE
                ORDER BY %s %s, id DESC
                LIMIT :limit OFFSET :offset
                """.formatted(column, direction);

        return jdbc.query(
                sql,
                new MapSqlParameterSource()
                        .addValue("owner", owner)
                        .addValue("limit", safeSize)
                        .addValue("offset", (long) safePage * safeSize),
                (rs, rowNum) -> new ConversationRecord(
                        rs.getObject("id", UUID.class),
                        rs.getString("title"),
                        toInstant(rs.getObject("created_at", OffsetDateTime.class)),
                        toInstant(rs.getObject("updated_at", OffsetDateTime.class))
                )
        );
    }

    @Transactional(readOnly = true)
    public long count(String owner) {
        Long total = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_conversations WHERE user_subject = :owner AND active = TRUE",
                new MapSqlParameterSource().addValue("owner", owner),
                Long.class
        );
        return total != null ? total : 0L;
    }

    public int rename(UUID id, String owner, String title) {
        return jdbc.update(
                """
                UPDATE ai_conversations
                SET title = :title, updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND user_subject = :owner AND active = TRUE
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("owner", owner)
                        .addValue("title", normalizeTitle(title))
        );
    }

    public int archive(UUID id, String owner) {
        return jdbc.update(
                """
                UPDATE ai_conversations
                SET active = FALSE, updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND user_subject = :owner AND active = TRUE
                """,
                new MapSqlParameterSource().addValue("id", id).addValue("owner", owner)
        );
    }

    private static Instant toInstant(OffsetDateTime odt) {
        return odt != null ? odt.toInstant() : Instant.now();
    }

    private static String normalizeTitle(String title) {
        if (title == null || title.isBlank()) {
            return "New conversation";
        }
        String singleLine = title.replaceAll("\\s+", " ").strip();
        return singleLine.length() <= 200 ? singleLine : singleLine.substring(0, 197) + "...";
    }

    public record ConversationRecord(UUID id, String title, Instant createdAt, Instant updatedAt) {
    }
}
