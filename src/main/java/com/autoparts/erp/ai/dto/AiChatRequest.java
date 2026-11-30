package com.autoparts.erp.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Request DTO for submitting a message to the AI assistant.
 *
 * <p>If conversationId is null, the application creates a new conversation.
 * Otherwise, the message is submitted to the specified conversation,
 * subject to conversation ownership and authorization checks.</p>
 *
 * @param conversationId existing conversation identifier, or null for a new conversation
 * @param message        user message content
 */
public record AiChatRequest(

        UUID conversationId,

        @NotBlank(message = "Message is required.")
        @Size(
                max = 8_000,
                message = "Message must not exceed 8000 characters."
        )
        String message

) {
}
