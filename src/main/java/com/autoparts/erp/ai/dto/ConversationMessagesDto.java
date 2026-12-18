package com.autoparts.erp.ai.dto;

import java.util.List;
import java.util.UUID;

public record ConversationMessagesDto(
        UUID conversationId,
        List<MessageDto> messages,
        String conversationSummary
) {
}
