package com.autoparts.erp.ai.exception;

/**
 * Raised when a conversation does not exist or is not accessible to the caller.
 *
 * <p>The same public message is used for both cases to avoid disclosing
 * whether another user's conversation exists.</p>
 */
public final class AiConversationNotFoundException extends AiException {

    private static final long serialVersionUID = 1L;

    public static final String ERROR_CODE = "AI_CONVERSATION_NOT_FOUND";

    public AiConversationNotFoundException() {
        super(
                ERROR_CODE,
                "Conversation not found or access denied."
        );
    }
}
