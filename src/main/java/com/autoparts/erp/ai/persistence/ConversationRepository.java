package com.autoparts.erp.ai.persistence;

import com.autoparts.erp.ai.dto.AiConversationResponse;
import com.autoparts.erp.ai.dto.AiMessageResponse;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persistence contract for user-owned AI conversations and their messages.
 */
public interface ConversationRepository {

    void create(UUID id, String owner, String title);

    /**
     * Backward-compatible alias for {@link #create(UUID, String, String)}.
     */
    default void createConversation(UUID id, String owner, String title) {
        create(id, owner, title);
    }

    boolean exists(UUID id, String owner);

    void saveMessage(UUID id, String role, String content);

    List<Map<String, Object>> recentMessages(UUID id, int limit);

    List<AiConversationResponse> conversations(
            String owner,
            int offset,
            int limit,
            String sortBy,
            String sortDir
    );

    long countConversations(String owner);

    List<AiMessageResponse> messages(UUID id);

    int rename(UUID id, String owner, String title);

    int archive(UUID id, String owner);
}
