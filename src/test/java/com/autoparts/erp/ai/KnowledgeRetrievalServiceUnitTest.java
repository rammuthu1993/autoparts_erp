package com.autoparts.erp.ai;

import com.autoparts.erp.ai.rag.domain.KnowledgeEvidence;
import com.autoparts.erp.ai.rag.persistence.KnowledgeRepository;
import com.autoparts.erp.ai.rag.retrieval.KnowledgeRetrievalService;
import com.autoparts.erp.ai.security.AiUserContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KnowledgeRetrievalServiceUnitTest {

    @Test
    void passesOnlyAllowlistedRolesToRepository() {
        KnowledgeRepository repository = mock(KnowledgeRepository.class);
        when(repository.search(eq("refund"), argThat(roles ->
                roles.size() == 2
                        && roles.contains("ROLE_ADMIN")
                        && roles.contains("ROLE_CASHIER")), eq(6)))
                .thenReturn(List.of());

        var service = new KnowledgeRetrievalService(repository);
        var user = new AiUserContext(
                "alice",
                Set.of("ROLE_ADMIN", "ROLE_CASHIER", "ROLE_SUPERUSER")
        );

        KnowledgeEvidence evidence = service.retrieve("refund", user);

        assertTrue(evidence.isEmpty());
        verify(repository).search(eq("refund"), argThat(roles ->
                roles.size() == 2
                        && roles.contains("ROLE_ADMIN")
                        && roles.contains("ROLE_CASHIER")), eq(6));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void avoidsRepositoryCallForBlankQuestionOrMissingUser() {
        KnowledgeRepository repository = mock(KnowledgeRepository.class);
        var service = new KnowledgeRetrievalService(repository);

        assertTrue(service.retrieve(" ", new AiUserContext("alice", Set.of())).isEmpty());
        assertTrue(service.retrieve("refund", null).isEmpty());
        verifyNoInteractions(repository);
    }
}
