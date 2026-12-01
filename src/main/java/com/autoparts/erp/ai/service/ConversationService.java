package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.repository.ConversationRepository;
import com.autoparts.erp.ai.repository.MessageRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages conversation lifecycle, ownership verification, message persistence,
 * and per-conversation working context for follow-up resolution.
 */
@Service
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final ConcurrentHashMap<UUID, ConversationState> states = new ConcurrentHashMap<>();

    public ConversationService(
            ConversationRepository conversationRepository,
            MessageRepository messageRepository
    ) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
    }

    public UUID ensureConversation(UUID requestedId, String owner, String firstMessage) {
        if (requestedId != null) {
            if (!conversationRepository.exists(requestedId, owner)) {
                throw new IllegalArgumentException("Conversation not found.");
            }
            return requestedId;
        }
        UUID id = UUID.randomUUID();
        conversationRepository.create(id, owner, firstMessage);
        return id;
    }

    public void requireOwned(UUID conversationId, String owner) {
        if (conversationId == null || !conversationRepository.exists(conversationId, owner)) {
            throw new IllegalArgumentException("Conversation not found.");
        }
    }

    public void saveUserMessage(UUID conversationId, String content) {
        messageRepository.saveMessage(conversationId, "USER", content);
    }

    public void saveAssistantMessage(UUID conversationId, String content) {
        messageRepository.saveMessage(conversationId, "ASSISTANT", content);
    }

    public String buildPromptContext(UUID conversationId) {
        List<MessageRepository.MessageRecord> recent = messageRepository.findMessages(conversationId, 12);
        if (recent.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (MessageRepository.MessageRecord m : recent) {
            sb.append(m.role()).append(": ").append(m.content()).append('\n');
        }
        return sb.toString().trim();
    }

    public ConversationState getState(UUID conversationId) {
        return conversationId == null
                ? ConversationState.empty()
                : states.getOrDefault(conversationId, ConversationState.empty());
    }

    public void updateState(
            UUID conversationId,
            String toolName,
            String domain,
            String searchTerm,
            LocalDate dateFrom,
            LocalDate dateTo,
            int limit,
            String lastEntityToken
    ) {
        if (conversationId == null) {
            return;
        }
        states.put(conversationId, new ConversationState(
                toolName,
                domain,
                searchTerm == null ? "" : searchTerm,
                dateFrom,
                dateTo,
                limit > 0 ? limit : 20,
                lastEntityToken == null ? "" : lastEntityToken
        ));
    }

    public List<ConversationRepository.ConversationRecord> list(String owner, int page, int size, String sortBy, String sortDir) {
        return conversationRepository.list(owner, page, size, sortBy, sortDir);
    }

    public long count(String owner) {
        return conversationRepository.count(owner);
    }

    public List<MessageRepository.MessageRecord> messages(UUID conversationId, String owner) {
        requireOwned(conversationId, owner);
        return messageRepository.findMessages(conversationId, 100);
    }

    public void rename(UUID conversationId, String owner, String title) {
        requireOwned(conversationId, owner);
        if (conversationRepository.rename(conversationId, owner, title) != 1) {
            throw new IllegalArgumentException("Conversation not found.");
        }
    }

    public void archive(UUID conversationId, String owner) {
        requireOwned(conversationId, owner);
        states.remove(conversationId);
        if (conversationRepository.archive(conversationId, owner) != 1) {
            throw new IllegalArgumentException("Conversation not found.");
        }
    }

    public record ConversationState(
            String lastToolName,
            String lastDomain,
            String lastSearchTerm,
            LocalDate lastDateFrom,
            LocalDate lastDateTo,
            int lastLimit,
            String lastEntityToken
    ) {
        public static ConversationState empty() {
            return new ConversationState(null, null, "", null, null, 20, "");
        }
    }
}
