package com.autoparts.erp.ai.resilience;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Centralized retry, backoff with jitter, and deadline-aware execution wrapper
 * for LLM provider calls.
 */
@Service
public class AiResilienceService {

    private static final Logger log = LoggerFactory.getLogger(AiResilienceService.class);

    private final int maxRetries;
    private final Duration initialBackoff;
    private final Duration maxBackoff;
    private final Duration overallDeadline;

    public AiResilienceService(
            @Value("${app.ai.resilience.max-retries:2}") int maxRetries,
            @Value("${app.ai.resilience.initial-backoff:750ms}") Duration initialBackoff,
            @Value("${app.ai.resilience.max-backoff:4s}") Duration maxBackoff,
            @Value("${app.ai.resilience.request-deadline:35s}") Duration overallDeadline
    ) {
        this.maxRetries = Math.max(0, maxRetries);
        this.initialBackoff = initialBackoff != null ? initialBackoff : Duration.ofMillis(750);
        this.maxBackoff = maxBackoff != null ? maxBackoff : Duration.ofSeconds(4);
        this.overallDeadline = overallDeadline != null ? overallDeadline : Duration.ofSeconds(35);
    }

    public <T> T execute(String operationName, Supplier<T> action, BooleanSupplier cancelledCheck) {
        Instant deadline = Instant.now().plus(overallDeadline);
        int attempt = 0;

        while (true) {
            if (cancelledCheck != null && cancelledCheck.getAsBoolean()) {
                throw new CancellationException("AI request cancelled.");
            }
            if (!Instant.now().isBefore(deadline)) {
                throw new AiProviderTimeoutException("AI request exceeded overall execution deadline.");
            }

            try {
                return action.get();
            } catch (RuntimeException ex) {
                if (cancelledCheck != null && cancelledCheck.getAsBoolean()) {
                    throw new CancellationException("AI request cancelled.");
                }
                if (isTimeout(ex)) {
                    if (attempt >= maxRetries) {
                        throw new AiProviderTimeoutException("AI provider timed out.", ex);
                    }
                } else if (!isRetryable(ex) || attempt >= maxRetries) {
                    throw new AiProviderResponseException("AI provider request failed.", ex);
                }

                attempt++;
                long baseMs = Math.min(maxBackoff.toMillis(), initialBackoff.toMillis() * (1L << (attempt - 1)));
                long jitterMs = ThreadLocalRandom.current().nextLong(Math.max(50L, baseMs / 2));
                long delayMs = Math.min(maxBackoff.toMillis(), baseMs + jitterMs);

                if (Instant.now().plusMillis(delayMs).isAfter(deadline)) {
                    throw new AiProviderTimeoutException("AI request deadline would be exceeded during retry.", ex);
                }
                log.warn("Retrying AI provider call. operation={}, attempt={}, delayMs={}",
                        operationName, attempt, delayMs);
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new CancellationException("AI request interrupted.");
                }
            }
        }
    }

    private static boolean isTimeout(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof TimeoutException || t instanceof SocketTimeoutException) {
                return true;
            }
            String msg = t.getMessage();
            if (msg != null && msg.toLowerCase().contains("timed out")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isRetryable(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String msg = t.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase();
                if (lower.contains("429") || lower.contains("502") || lower.contains("503")
                        || lower.contains("504") || lower.contains("connection reset")) {
                    return true;
                }
            }
        }
        return false;
    }
}
