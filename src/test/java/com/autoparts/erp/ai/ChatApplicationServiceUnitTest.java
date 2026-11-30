package com.autoparts.erp.ai;

import com.autoparts.erp.ai.application.AiRequestRateLimiter;
import com.autoparts.erp.ai.application.ChatApplicationService;
import com.autoparts.erp.ai.application.ChatOrchestrator;
import com.autoparts.erp.ai.application.ConversationExecutionGuard;
import com.autoparts.erp.ai.dto.AiChatRequest;
import com.autoparts.erp.ai.exception.AiConversationNotFoundException;
import com.autoparts.erp.ai.persistence.ConversationRepository;
import com.autoparts.erp.ai.security.AiUserContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChatApplicationServiceUnitTest {

    private ConversationRepository repository;
    private ChatOrchestrator orchestrator;
    private ChatApplicationService service;
    private final AiUserContext user = new AiUserContext("alice", Set.of("ROLE_ADMIN"));

    @BeforeEach
    void setUp() {
        repository = mock(ConversationRepository.class);
        orchestrator = mock(ChatOrchestrator.class);
        service = new ChatApplicationService(
                repository,
                orchestrator,
                new AiRequestRateLimiter(),
                new ConversationExecutionGuard()
        );
        when(repository.recentMessages(any(UUID.class), anyInt())).thenReturn(List.of());
    }

    @Test
    void createsConversationAndPersistsBothSidesOfExchange() {
        when(orchestrator.answer(eq("How many products?"), eq(""), eq(user)))
                .thenReturn("There are 42 products.");

        var response = service.chat(new AiChatRequest(null, "  How many products?  "), user);

        assertNotNull(response.conversationId());
        assertEquals("There are 42 products.", response.response());
        verify(repository).create(
                eq(response.conversationId()), eq("alice"), eq("How many products?")
        );
        verify(repository).saveMessage(response.conversationId(), "USER", "How many products?");
        verify(repository).saveMessage(
                response.conversationId(), "ASSISTANT", "There are 42 products."
        );
    }

    @Test
    void rejectsBlankMessageBeforeRepositoryAccess() {
        assertThrows(IllegalArgumentException.class,
                () -> service.chat(new AiChatRequest(null, " "), user));
        verifyNoInteractions(repository, orchestrator);
    }

    @Test
    void rejectsConversationNotOwnedByCurrentUser() {
        UUID id = UUID.randomUUID();
        when(repository.exists(id, "alice")).thenReturn(false);

        assertThrows(AiConversationNotFoundException.class,
                () -> service.chat(new AiChatRequest(id, "hello"), user));
        verify(repository, never()).saveMessage(any(), anyString(), anyString());
        verifyNoInteractions(orchestrator);
    }

    @Test
    void rejectsEmptyOrBlankOrchestrationResponse() {
        when(orchestrator.answer(anyString(), anyString(), eq(user))).thenReturn("  ");

        assertThrows(IllegalStateException.class,
                () -> service.chat(new AiChatRequest(null, "hello"), user));
        verify(repository).saveMessage(any(UUID.class), eq("USER"), eq("hello"));
        verify(repository, never()).saveMessage(any(UUID.class), eq("ASSISTANT"), anyString());
    }

    @Test
    void rejectsUnsupportedPaginationSortBeforeQuerying() {
        assertThrows(IllegalArgumentException.class,
                () -> service.conversations(user, 0, 20, "title;drop table", "asc"));
        verifyNoInteractions(repository);
    }
}
