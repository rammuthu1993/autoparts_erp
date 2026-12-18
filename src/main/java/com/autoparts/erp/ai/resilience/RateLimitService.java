package com.autoparts.erp.ai.resilience;

import com.autoparts.erp.ai.model.RateLimitWindow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Provides per-user fixed-window rate limiting, global concurrency bounds,
 * and per-conversation mutual exclusion.
 */
@Service
public class RateLimitService {

    private final boolean enabled;
    private final int maxRequestsPerWindow;
    private final long windowMillis;
    private final Semaphore globalLimiter;
    private final ConcurrentHashMap<String, RateLimitWindow> userWindows = new ConcurrentHashMap<>();
    private final Set<UUID> activeConversations = ConcurrentHashMap.newKeySet();

    public RateLimitService(
            @Value("${app.ai.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.ai.rate-limit.requests-per-minute:20}") int maxRequestsPerWindow,
            @Value("${app.ai.rate-limit.window-seconds:60}") int windowSeconds,
            @Value("${app.ai.rate-limit.max-concurrent-executions:10}") int maxConcurrentExecutions
    ) {
        this.enabled = enabled;
        this.maxRequestsPerWindow = Math.max(1, maxRequestsPerWindow);
        this.windowMillis = Math.max(1L, windowSeconds) * 1000L;
        this.globalLimiter = new Semaphore(Math.max(1, maxConcurrentExecutions), true);
    }

    public void checkUserRateLimit(String subject) {
        if (!enabled || subject == null || subject.isBlank()) {
            return;
        }
        long now = Instant.now().toEpochMilli();
        RateLimitWindow window = userWindows.compute(subject, (k, existing) -> {
            if (existing == null || now - existing.windowStartMs() >= windowMillis) {
                return new RateLimitWindow(now, new AtomicInteger(1));
            }
            existing.count().incrementAndGet();
            return existing;
        });

        if (window.count().get() > maxRequestsPerWindow) {
            long remainingMs = Math.max(1000L, windowMillis - (now - window.windowStartMs()));
            long retryAfter = (long) Math.ceil(remainingMs / 1000.0);
            throw new AiRateLimitExceededException(
                    "Too many AI requests. Please retry after " + retryAfter + " seconds.",
                    retryAfter
            );
        }
    }

    public AutoCloseable acquireExecutionPermit(UUID conversationId) {
        if (!globalLimiter.tryAcquire()) {
            throw new AiRateLimitExceededException(
                    "AI service is currently at maximum concurrent capacity. Please retry shortly.",
                    2L
            );
        }
        if (conversationId != null && !activeConversations.add(conversationId)) {
            globalLimiter.release();
            throw new AiExecutionInProgressException(
                    "Another AI request is already running for this conversation."
            );
        }
        return () -> {
            if (conversationId != null) {
                activeConversations.remove(conversationId);
            }
            globalLimiter.release();
        };
    }
}
