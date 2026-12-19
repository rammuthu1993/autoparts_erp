package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.enums.AnswerFocus;
import com.autoparts.erp.ai.enums.IntentType;
import com.autoparts.erp.ai.model.Citation;
import com.autoparts.erp.ai.model.ConversationRecord;
import com.autoparts.erp.ai.model.ConversationState;
import com.autoparts.erp.ai.model.MessageRecord;
import com.autoparts.erp.ai.repository.ConversationRepository;
import com.autoparts.erp.ai.repository.MessageRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
    private final ConversationMemoryService memoryService;
    private final ConcurrentHashMap<String, ConversationState> states = new ConcurrentHashMap<>();

    public ConversationService(
            ConversationRepository conversationRepository,
            MessageRepository messageRepository
    ) {
        this(conversationRepository, messageRepository, null);
    }

    @Autowired
    public ConversationService(
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            ConversationMemoryService memoryService
    ) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.memoryService = memoryService;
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
        saveAssistantMessage(conversationId, content, List.of());
    }

    public void saveAssistantMessage(UUID conversationId, String content, List<Citation> citations) {
        messageRepository.saveMessage(conversationId, "ASSISTANT", content, citations);
    }

    public void submitFeedback(UUID conversationId, long messageId, String owner, String feedback) {
        requireOwned(conversationId, owner);
        if (messageRepository.updateFeedback(conversationId, messageId, owner, feedback) != 1) {
            throw new IllegalArgumentException("Message not found.");
        }
    }

    public String buildPromptContext(UUID conversationId) {
        List<MessageRecord> recent = messageRepository.findMessages(conversationId, 12);
        if (recent.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (MessageRecord m : recent) {
            sb.append(m.role()).append(": ").append(m.content()).append('\n');
        }
        return sb.toString().trim();
    }

    public ConversationState getState(UUID conversationId) {
        if (conversationId == null) {
            return ConversationState.empty();
        }
        ConversationState direct = states.get(stateKey(null, conversationId));
        if (direct != null) {
            return direct;
        }
        String suffix = ":" + conversationId;
        for (Map.Entry<String, ConversationState> entry : states.entrySet()) {
            if (entry.getKey().endsWith(suffix)) {
                return entry.getValue();
            }
        }
        return ConversationState.empty();
    }

    public ConversationState getState(UUID conversationId, String owner) {
        if (conversationId == null) {
            return ConversationState.empty();
        }
        String key = stateKey(owner, conversationId);
        ConversationState inMemory = states.get(key);
        if (inMemory != null) {
            return inMemory;
        }
        if (memoryService != null && owner != null && !owner.isBlank()) {
            ConversationState restored = memoryService.load(conversationId, owner);
            if (restored != null && restored.lastToolName() != null) {
                states.put(key, restored);
                return restored;
            }
        }
        return ConversationState.empty();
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
        updateState(
                conversationId, null, toolName, domain, searchTerm, dateFrom, dateTo, limit,
                lastEntityToken, AnswerFocus.ENTITY_DETAILS, "", "", null,
                lastEntityToken != null && !lastEntityToken.isBlank() ? List.of(lastEntityToken) : List.of(),
                List.of()
        );
    }

    public void updateState(
            UUID conversationId,
            String owner,
            String toolName,
            String domain,
            String searchTerm,
            LocalDate dateFrom,
            LocalDate dateTo,
            int limit,
            String lastEntityToken,
            AnswerFocus answerFocus,
            String userQuestion,
            String assistantAnswer,
            IntentType intent,
            List<String> entityTokens,
            List<Map<String, Object>> resultRows
    ) {
        if (conversationId == null) {
            return;
        }
        List<Map<String, Object>> cappedRows = resultRows != null && resultRows.size() > 25
                ? resultRows.subList(0, 25)
                : (resultRows != null ? resultRows : List.of());
        ConversationState next = new ConversationState(
                toolName,
                domain,
                searchTerm == null ? "" : searchTerm,
                dateFrom,
                dateTo,
                limit > 0 ? limit : 20,
                lastEntityToken == null ? "" : lastEntityToken,
                answerFocus != null ? answerFocus : AnswerFocus.ENTITY_DETAILS,
                userQuestion == null ? "" : userQuestion,
                assistantAnswer == null ? "" : assistantAnswer,
                intent,
                entityTokens != null ? List.copyOf(entityTokens) : List.of(),
                List.copyOf(cappedRows)
        );
        states.put(stateKey(owner, conversationId), next);
        if (memoryService != null && owner != null && !owner.isBlank()) {
            memoryService.save(conversationId, owner, next);
        }
    }

    private static String stateKey(String owner, UUID conversationId) {
        return (owner != null ? owner : "") + ":" + conversationId;
    }

    public List<ConversationRecord> list(String owner, int page, int size, String sortBy, String sortDir) {
        return conversationRepository.list(owner, page, size, sortBy, sortDir);
    }

    public long count(String owner) {
        return conversationRepository.count(owner);
    }

    public List<MessageRecord> messages(UUID conversationId, String owner) {
        requireOwned(conversationId, owner);
        return messageRepository.findMessages(conversationId, 100);
    }

    public String getConversationSummary(UUID conversationId, String owner) {
        ConversationState state = getState(conversationId, owner);
        if (state == null || state.lastToolName() == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        if (state.lastDomain() != null) {
            sb.append("Domain: ").append(state.lastDomain());
        }
        if (!sb.isEmpty()) sb.append(" · ");
        sb.append("Last query: ").append(state.lastToolName());
        if (state.lastEntityTokens() != null && !state.lastEntityTokens().isEmpty()) {
            sb.append(" · Entities: ").append(String.join(", ", state.lastEntityTokens()));
        }
        return sb.toString();
    }

    public void rename(UUID conversationId, String owner, String title) {
        requireOwned(conversationId, owner);
        if (conversationRepository.rename(conversationId, owner, title) != 1) {
            throw new IllegalArgumentException("Conversation not found.");
        }
    }

    public void archive(UUID conversationId, String owner) {
        requireOwned(conversationId, owner);
        states.remove(stateKey(owner, conversationId));
        if (memoryService != null) {
            memoryService.evict(conversationId, owner);
        }
        if (conversationRepository.archive(conversationId, owner) != 1) {
            throw new IllegalArgumentException("Conversation not found.");
        }
    }
}
