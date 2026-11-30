package com.autoparts.erp.ai;

import com.autoparts.erp.ai.exception.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AiExceptionUnitTest {

    @Test
    void conversationNotFoundUsesNonDisclosureMessageAndStableCode() {
        var exception = new AiConversationNotFoundException();
        assertEquals(AiConversationNotFoundException.ERROR_CODE, exception.errorCode());
        assertEquals("Conversation not found or access denied.", exception.getMessage());
    }

    @Test
    void providerExceptionsPreserveCauseWithoutChangingErrorCode() {
        RuntimeException cause = new RuntimeException("internal");
        var exception = new AiProviderTimeoutException("Timed out", cause);

        assertEquals(AiProviderTimeoutException.ERROR_CODE, exception.errorCode());
        assertSame(cause, exception.getCause());
    }

    @Test
    void rateLimitExceptionRequiresPositiveRetryAfter() {
        var exception = new AiRateLimitExceededException("Slow down", 3);
        assertEquals(3, exception.retryAfterSeconds());
        assertThrows(IllegalArgumentException.class,
                () -> new AiRateLimitExceededException("Slow down", 0));
    }
}
