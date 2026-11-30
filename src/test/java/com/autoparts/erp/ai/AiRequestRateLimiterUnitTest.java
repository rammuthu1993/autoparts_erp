package com.autoparts.erp.ai;

import com.autoparts.erp.ai.application.AiRequestRateLimiter;
import com.autoparts.erp.ai.exception.AiRateLimitExceededException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AiRequestRateLimiterUnitTest {

    @Test
    void permitsTwentyRequestsPerSubjectWithinDefaultWindow() {
        var limiter = new AiRequestRateLimiter();
        for (int index = 0; index < 20; index++) {
            limiter.check("alice");
        }

        var exception = assertThrows(
                AiRateLimitExceededException.class,
                () -> limiter.check("alice")
        );
        assertEquals(AiRateLimitExceededException.ERROR_CODE, exception.errorCode());
        assertTrue(exception.retryAfterSeconds() >= 1);
    }

    @Test
    void tracksSubjectsIndependently() {
        var limiter = new AiRequestRateLimiter();
        for (int index = 0; index < 20; index++) {
            limiter.check("alice");
        }

        assertDoesNotThrow(() -> limiter.check("bob"));
    }

    @Test
    void rejectsBlankSubject() {
        var limiter = new AiRequestRateLimiter();
        assertThrows(IllegalArgumentException.class, () -> limiter.check(" "));
    }
}
