package com.autoparts.erp.ai.application;

import com.autoparts.erp.ai.dto.*;
import com.autoparts.erp.ai.exception.AiConversationNotFoundException;
import com.autoparts.erp.ai.persistence.ConversationRepository;
import com.autoparts.erp.ai.security.AiUserContext;
import com.autoparts.erp.common.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ChatApplicationService {

    private static final int HISTORY_LIMIT = 20;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_PAGE_OFFSET = Integer.MAX_VALUE;
    private static final int MAX_TITLE_LENGTH = 80;
    private static final String SORT_UPDATED_AT = "updatedAt";

    private final ConversationRepository repository;
    private final ChatOrchestrator orchestrator;
    private final AiRequestRateLimiter rateLimiter;
    private final ConversationExecutionGuard executionGuard;

    public ChatApplicationService(
            ConversationRepository repository,
            ChatOrchestrator orchestrator,
            AiRequestRateLimiter rateLimiter,
            ConversationExecutionGuard executionGuard
    ) {
        this.repository = repository;
        this.orchestrator = orchestrator;
        this.rateLimiter = rateLimiter;
        this.executionGuard = executionGuard;
    }

    public AiChatResponse chat(AiChatRequest request, AiUserContext user) {
        if (request == null || !StringUtils.hasText(request.message())) {
            throw new IllegalArgumentException("Message must not be blank");
        }
        if (user == null || !StringUtils.hasText(user.subject())) {
            throw new IllegalArgumentException("Authenticated AI user context is required");
        }

        String message = request.message().trim();
        rateLimiter.check(user.subject());

        UUID conversationId = request.conversationId() == null
                ? UUID.randomUUID()
                : request.conversationId();

        try (ConversationExecutionGuard.Lease ignored =
                     executionGuard.acquire(conversationId)) {

            if (request.conversationId() == null) {
                repository.create(conversationId, user.subject(), createTitle(message));
            } else {
                requireOwned(conversationId, user.subject());
            }

            String history = repository.recentMessages(conversationId, HISTORY_LIMIT)
                    .stream()
                    .map(row -> String.valueOf(row.get("role"))
                            + ": "
                            + String.valueOf(row.get("content")))
                    .collect(Collectors.joining("\n"));

            repository.saveMessage(conversationId, "USER", message);

            // The provider call is intentionally outside a database transaction:
            // do not hold DB connections/locks while waiting on an external LLM.
            // A production implementation should persist execution status/error
            // and support retry/idempotency with a request identifier.
            String answer = orchestrator.answer(message, history, user);
            if (!StringUtils.hasText(answer)) {
                throw new IllegalStateException("AI orchestration returned an empty answer");
            }

            repository.saveMessage(conversationId, "ASSISTANT", answer.trim());
            return new AiChatResponse(conversationId, answer.trim(), Instant.now());
        }
    }

    public List<AiConversationResponse> conversations(AiUserContext user) {
        requireUser(user);
        return repository.conversations(
                user.subject(), 0, MAX_PAGE_SIZE, SORT_UPDATED_AT, "desc"
        );
    }

    public PageResponse<AiConversationResponse> conversations(
            AiUserContext user,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        requireUser(user);

        if (page < 0) {
            throw new IllegalArgumentException("page must be zero or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException(
                    "size must be between 1 and " + MAX_PAGE_SIZE
            );
        }

        // Keep the sort contract intentionally narrow until the repository
        // implementation explicitly supports additional safe sort expressions.
        if (!SORT_UPDATED_AT.equals(sortBy)) {
            throw new IllegalArgumentException("Unsupported sortBy value");
        }

        String normalizedDirection;
        if ("asc".equalsIgnoreCase(sortDir)) {
            normalizedDirection = "asc";
        } else if ("desc".equalsIgnoreCase(sortDir)) {
            normalizedDirection = "desc";
        } else {
            throw new IllegalArgumentException("sortDir must be asc or desc");
        }

        long offset = (long) page * size;
        if (offset > MAX_PAGE_OFFSET) {
            throw new IllegalArgumentException("Pagination offset is too large");
        }

        List<AiConversationResponse> content = repository.conversations(
                user.subject(), (int) offset, size, SORT_UPDATED_AT, normalizedDirection
        );

        return PageResponse.of(
                content,
                page,
                size,
                repository.countConversations(user.subject())
        );
    }

    public AiConversationMessagesResponse messages(UUID id, AiUserContext user) {
        requireUser(user);
        requireOwned(id, user.subject());
        return new AiConversationMessagesResponse(id, repository.messages(id));
    }

    public AiConversationResponse rename(
            UUID id,
            String title,
            AiUserContext user
    ) {
        requireUser(user);
        if (!StringUtils.hasText(title)) {
            throw new IllegalArgumentException("Conversation title must not be blank");
        }

        String normalizedTitle = title.trim();
        if (normalizedTitle.length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException(
                    "Conversation title must not exceed " + MAX_TITLE_LENGTH + " characters"
            );
        }

        requireOwned(id, user.subject());

        if (repository.rename(id, user.subject(), normalizedTitle) != 1) {
            throw new AiConversationNotFoundException();
        }

        return repository.conversations(
                        user.subject(), 0, MAX_PAGE_SIZE, SORT_UPDATED_AT, "desc"
                ).stream()
                .filter(conversation -> conversation.id().equals(id))
                .findFirst()
                .orElseThrow(AiConversationNotFoundException::new);
    }

    public void archive(UUID id, AiUserContext user) {
        requireUser(user);
        if (repository.archive(id, user.subject()) != 1) {
            throw new AiConversationNotFoundException();
        }
    }

    /**
     * Cancellation is not implemented by the current synchronous orchestration
     * contract. Returning false is honest, but the API should not advertise this
     * as a functioning cancellation feature until execution handles/futures and
     * provider cancellation are implemented.
     */
    public boolean cancel(UUID id, AiUserContext user) {
        requireUser(user);
        requireOwned(id, user.subject());
        return false;
    }

    private void requireOwned(UUID id, String owner) {
        if (id == null || !repository.exists(id, owner)) {
            throw new AiConversationNotFoundException();
        }
    }

    private static void requireUser(AiUserContext user) {
        if (user == null || !StringUtils.hasText(user.subject())) {
            throw new IllegalArgumentException("Authenticated AI user context is required");
        }
    }

    private static String createTitle(String message) {
        String normalized = message.replaceAll("\\s+", " ").trim();
        return normalized.substring(0, Math.min(normalized.length(), MAX_TITLE_LENGTH));
    }
}
