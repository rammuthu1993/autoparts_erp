package com.autoparts.erp.ai.rag.retrieval;

import com.autoparts.erp.ai.rag.domain.KnowledgeEvidence;
import com.autoparts.erp.ai.rag.persistence.KnowledgeRepository;
import com.autoparts.erp.ai.security.AiUserContext;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * Applies the application's role allowlist before retrieving approved
 * knowledge evidence. Repository filtering remains the final access boundary.
 */
@Service
public class KnowledgeRetrievalService {

    private static final List<String> ALLOWED_ROLES = List.of(
            "ROLE_ADMIN",
            "ROLE_MANAGER",
            "ROLE_CASHIER"
    );

    private final KnowledgeRepository repository;

    public KnowledgeRetrievalService(KnowledgeRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public KnowledgeEvidence retrieve(String question, AiUserContext user) {
        if (question == null || question.isBlank() || user == null) {
            return new KnowledgeEvidence(List.of());
        }

        List<String> roles = user.authorities() == null
                ? List.of()
                : user.authorities().stream()
                        .filter(Objects::nonNull)
                        .map(String::strip)
                        .filter(ALLOWED_ROLES::contains)
                        .distinct()
                        .toList();

        return new KnowledgeEvidence(repository.search(question, roles, 6));
    }
}
