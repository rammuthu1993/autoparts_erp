package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.rag.RagService;
import com.autoparts.erp.ai.repository.ConversationRepository;
import com.autoparts.erp.ai.repository.MessageRepository;
import com.autoparts.erp.ai.resilience.AiProviderResponseException;
import com.autoparts.erp.ai.resilience.AiProviderTimeoutException;
import com.autoparts.erp.ai.resilience.RateLimitService;
import com.autoparts.erp.ai.security.AiSecurityService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Coordinates AI chat execution, rate limiting, concurrency, cancellation,
 * idempotency caching, and conversation persistence.
 */
@Service
public class ChatService {

    private final ConversationService conversationService;
    private final AiOrchestrator orchestrator;
    private final RateLimitService rateLimitService;
    private final ExecutorService executor;
    private final Duration requestDeadline;
    private final ConcurrentHashMap<UUID, ActiveRun> activeRuns = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ChatResult> idempotencyCache = new ConcurrentHashMap<>();

    public ChatService(
            ConversationService conversationService,
            AiOrchestrator orchestrator,
            RateLimitService rateLimitService,
            @Qualifier("aiExecutionExecutor") ExecutorService executor,
            @Value("${app.ai.resilience.request-deadline:35s}") Duration requestDeadline
    ) {
        this.conversationService = conversationService;
        this.orchestrator = orchestrator;
        this.rateLimitService = rateLimitService;
        this.executor = executor;
        this.requestDeadline = requestDeadline != null ? requestDeadline : Duration.ofSeconds(35);
    }

    public ChatResult chat(
            UUID requestedConversationId,
            String message,
            String idempotencyKey,
            AiSecurityService.AiUser user
    ) {
        if (!StringUtils.hasText(message)) {
            throw new IllegalArgumentException("Message must not be blank");
        }
        String cleanMessage = message.trim();
        rateLimitService.checkUserRateLimit(user.subject());

        String cacheKey = StringUtils.hasText(idempotencyKey)
                ? user.subject() + ":" + (requestedConversationId != null ? requestedConversationId : "NEW") + ":" + idempotencyKey.trim()
                : null;
        if (cacheKey != null) {
            ChatResult cached = idempotencyCache.get(cacheKey);
            if (cached != null) {
                return cached;
            }
        }

        UUID conversationId = conversationService.ensureConversation(requestedConversationId, user.subject(), cleanMessage);
        try (AutoCloseable permit = rateLimitService.acquireExecutionPermit(conversationId)) {
            conversationService.saveUserMessage(conversationId, cleanMessage);

            AtomicBoolean cancelled = new AtomicBoolean(false);
            Future<ResponseService.OrchestratedResponse> future = executor.submit(
                    () -> orchestrator.handle(conversationId, cleanMessage, user, cancelled::get)
            );
            activeRuns.put(conversationId, new ActiveRun(user.subject(), cancelled, future));

            try {
                ResponseService.OrchestratedResponse response = future.get(requestDeadline.toMillis(), TimeUnit.MILLISECONDS);
                if (cancelled.get()) {
                    throw new CancellationException("AI request was cancelled.");
                }
                conversationService.saveAssistantMessage(conversationId, response.text());
                ChatResult result = new ChatResult(conversationId, response.text(), Instant.now(), response.citations());
                if (cacheKey != null) {
                    if (idempotencyCache.size() > 1000) {
                        idempotencyCache.clear();
                    }
                    idempotencyCache.put(cacheKey, result);
                }
                return result;
            } catch (TimeoutException ex) {
                cancelled.set(true);
                future.cancel(true);
                throw new AiProviderTimeoutException("AI request exceeded execution deadline.", ex);
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause();
                if (cause instanceof RuntimeException re) {
                    throw re;
                }
                throw new AiProviderResponseException("AI execution failed.", cause);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                cancelled.set(true);
                future.cancel(true);
                throw new CancellationException("AI request interrupted.");
            } finally {
                activeRuns.remove(conversationId);
            }
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AiProviderResponseException("Failed to release AI execution permit.", ex);
        }
    }

    public List<ConversationRepository.ConversationRecord> listConversations(String owner, int page, int size, String sortBy, String sortDir) {
        return conversationService.list(owner, page, size, sortBy, sortDir);
    }

    public long countConversations(String owner) {
        return conversationService.count(owner);
    }

    public List<MessageRepository.MessageRecord> getMessages(UUID conversationId, String owner) {
        return conversationService.messages(conversationId, owner);
    }

    public void renameConversation(UUID conversationId, String owner, String title) {
        conversationService.rename(conversationId, owner, title);
    }

    public void archiveConversation(UUID conversationId, String owner) {
        conversationService.archive(conversationId, owner);
    }

    public boolean cancel(UUID conversationId, String owner) {
        conversationService.requireOwned(conversationId, owner);
        ActiveRun run = activeRuns.get(conversationId);
        if (run != null && run.owner().equals(owner)) {
            run.cancelled().set(true);
            run.future().cancel(true);
            return true;
        }
        return false;
    }

    private record ActiveRun(String owner, AtomicBoolean cancelled, Future<?> future) {
    }

    public record ChatResult(
            UUID conversationId,
            String response,
            Instant timestamp,
            List<RagService.Citation> citations
    ) {
    }
}
