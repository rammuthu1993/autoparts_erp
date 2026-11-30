package com.autoparts.erp.ai.application;

import com.autoparts.erp.ai.exception.AiRateLimitExceededException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded, process-local fixed-window limiter.
 *
 * IMPORTANT: This protects a single application instance only. For a horizontally
 * scaled production deployment, replace the storage with a shared Redis-backed
 * limiter (for example Bucket4j + Redis) so all instances enforce the same quota.
 */
@Component
public class AiRequestRateLimiter {

    private static final int DEFAULT_MAXIMUM_REQUESTS = 20;
    private static final long DEFAULT_WINDOW_MILLIS = 60_000L;
    private static final int MAX_TRACKED_SUBJECTS = 50_000;
    private static final long CLEANUP_EVERY = 256L;

    private record Window(long startedAtMillis, int requestCount) {}

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;
    private final int maximumRequests;
    private final long windowMillis;
    private final AtomicLong checks = new AtomicLong();

    public AiRequestRateLimiter() {
        this(Clock.systemUTC(), DEFAULT_MAXIMUM_REQUESTS, DEFAULT_WINDOW_MILLIS);
    }

    AiRequestRateLimiter(Clock clock, int maximumRequests, long windowMillis) {
        this.clock = Objects.requireNonNull(clock, "clock");
        if (maximumRequests < 1) {
            throw new IllegalArgumentException("maximumRequests must be positive");
        }
        if (windowMillis < 1) {
            throw new IllegalArgumentException("windowMillis must be positive");
        }
        this.maximumRequests = maximumRequests;
        this.windowMillis = windowMillis;
    }

    public void check(String subject) {
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("Rate-limit subject must not be blank");
        }

        long now = clock.millis();
        evictExpiredEntriesPeriodically(now);

        Window updated = windows.compute(subject, (key, current) -> {
            if (current == null || now - current.startedAtMillis() >= windowMillis) {
                return new Window(now, 1);
            }
            return new Window(current.startedAtMillis(), current.requestCount() + 1);
        });

        if (updated.requestCount() > maximumRequests) {
            long retryAfterSeconds = Math.max(
                    1L,
                    (updated.startedAtMillis() + windowMillis - now + 999L) / 1000L
            );
            throw new AiRateLimitExceededException(
                    "AI request limit exceeded. Please retry later.",
                    retryAfterSeconds
            );
        }

        // Fail closed rather than allowing attacker-controlled subjects to grow
        // the map without limit. Expired entries are evicted before this check.
        if (windows.size() > MAX_TRACKED_SUBJECTS) {
            windows.remove(subject, updated);
            throw new AiRateLimitExceededException(
                    "AI request capacity is temporarily unavailable. Please retry later.",
                    1L
            );
        }
    }

    private void evictExpiredEntriesPeriodically(long now) {
        if (checks.incrementAndGet() % CLEANUP_EVERY != 0) {
            return;
        }
        windows.entrySet().removeIf(entry ->
                now - entry.getValue().startedAtMillis() >= windowMillis
        );
    }
}
