package com.autoparts.erp.ai;

import com.autoparts.erp.ai.persistence.JdbcConversationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JdbcConversationRepositoryUnitTest {

    @Test
    void createUsesBoundParameters() {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        var repository = new JdbcConversationRepository(jdbc);
        UUID id = UUID.randomUUID();

        repository.create(id, "alice", "My conversation");

        verify(jdbc).update(
                contains("INSERT INTO ai_conversations"),
                argThat((MapSqlParameterSource parameters) ->
                        id.equals(parameters.getValue("id"))
                                && "alice".equals(parameters.getValue("owner"))
                                && "My conversation".equals(parameters.getValue("title")))
        );
    }

    @Test
    void saveMessageUsesAtomicActiveConversationCte() {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        when(jdbc.update(anyString(), any(MapSqlParameterSource.class))).thenReturn(1);
        var repository = new JdbcConversationRepository(jdbc);
        UUID id = UUID.randomUUID();

        repository.saveMessage(id, "USER", "hello");

        verify(jdbc).update(
                argThat(sql -> sql.contains("WITH active_conversation")
                        && sql.contains("RETURNING id")
                        && sql.contains("INSERT INTO ai_messages")),
                any(MapSqlParameterSource.class)
        );
    }

    @Test
    void saveMessageFailsWhenConversationIsUnavailable() {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        when(jdbc.update(anyString(), any(MapSqlParameterSource.class))).thenReturn(0);
        var repository = new JdbcConversationRepository(jdbc);

        assertThrows(IllegalStateException.class,
                () -> repository.saveMessage(UUID.randomUUID(), "USER", "hello"));
    }

    @Test
    void rejectsInvalidCreateArguments() {
        var repository = new JdbcConversationRepository(
                mock(NamedParameterJdbcTemplate.class)
        );

        assertThrows(NullPointerException.class,
                () -> repository.create(null, "alice", "title"));
        assertThrows(IllegalArgumentException.class,
                () -> repository.create(UUID.randomUUID(), " ", "title"));
        assertThrows(IllegalArgumentException.class,
                () -> repository.create(UUID.randomUUID(), "alice", " "));
    }
}
