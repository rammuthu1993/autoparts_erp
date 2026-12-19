package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.dto.ChatResponse;
import com.autoparts.erp.ai.dto.CitationDto;
import com.autoparts.erp.ai.model.ActiveRun;
import com.autoparts.erp.ai.model.AiUser;
import com.autoparts.erp.ai.model.ChatResult;
import com.autoparts.erp.ai.model.ConversationRecord;
import com.autoparts.erp.ai.model.MessageRecord;
import com.autoparts.erp.ai.model.OrchestratedResponse;
import com.autoparts.erp.ai.resilience.AiProviderResponseException;
import com.autoparts.erp.ai.resilience.AiProviderTimeoutException;
import com.autoparts.erp.ai.resilience.RateLimitService;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
	private static final Logger log = LoggerFactory.getLogger(ChatService.class);

	public ChatService(ConversationService conversationService, AiOrchestrator orchestrator,
			RateLimitService rateLimitService, @Qualifier("aiExecutionExecutor") ExecutorService executor,
			@Value("${app.ai.resilience.request-deadline:35s}") Duration requestDeadline) {
		this.conversationService = conversationService;
		this.orchestrator = orchestrator;
		this.rateLimitService = rateLimitService;
		this.executor = executor;
		this.requestDeadline = requestDeadline != null ? requestDeadline : Duration.ofSeconds(35);
	}

	public ChatResult chat(UUID requestedConversationId, String message, String idempotencyKey,
			AiUser user) {
		if (!StringUtils.hasText(message)) {
			throw new IllegalArgumentException("Message must not be blank");
		}
		String cleanMessage = message.trim();
		rateLimitService.checkUserRateLimit(user.subject());

		String cacheKey = StringUtils.hasText(idempotencyKey)
				? user.subject() + ":" + (requestedConversationId != null ? requestedConversationId : "NEW") + ":"
						+ idempotencyKey.trim()
				: null;
		log.info(cacheKey,"reach service");
		if (cacheKey != null) {
			ChatResult cached = idempotencyCache.get(cacheKey);
			if (cached != null) {
				log.info(cached+" reach service");
				return cached;
			}
		}

		UUID conversationId = conversationService.ensureConversation(requestedConversationId, user.subject(),
				cleanMessage);
		try (AutoCloseable permit = rateLimitService.acquireExecutionPermit(conversationId)) {
			conversationService.saveUserMessage(conversationId, cleanMessage);
            log.info("reach char service");
			AtomicBoolean cancelled = new AtomicBoolean(false);
			Future<OrchestratedResponse> future = executor
					.submit(() -> orchestrator.handle(conversationId, cleanMessage, user, cancelled::get));
			activeRuns.put(conversationId, new ActiveRun(user.subject(), cancelled, future));

			try {
				OrchestratedResponse response = future.get(requestDeadline.toMillis(),
						TimeUnit.MILLISECONDS);
				if (cancelled.get()) {
					throw new CancellationException("AI request was cancelled.");
				}
				conversationService.saveAssistantMessage(conversationId, response.text(), response.citations());
				ChatResult result = new ChatResult(conversationId, response.text(), Instant.now(),
						response.citations());
				log.info(result.response()+" result reach service");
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

	public List<ConversationRecord> listConversations(String owner, int page, int size,
			String sortBy, String sortDir) {
		return conversationService.list(owner, page, size, sortBy, sortDir);
	}

	public long countConversations(String owner) {
		return conversationService.count(owner);
	}

	public List<MessageRecord> getMessages(UUID conversationId, String owner) {
		return conversationService.messages(conversationId, owner);
	}

	public String getConversationSummary(UUID conversationId, String owner) {
		return conversationService.getConversationSummary(conversationId, owner);
	}

	public void renameConversation(UUID conversationId, String owner, String title) {
		conversationService.rename(conversationId, owner, title);
	}

	public void archiveConversation(UUID conversationId, String owner) {
		conversationService.archive(conversationId, owner);
	}

	public void submitFeedback(UUID conversationId, long messageId, String owner, String feedback) {
		conversationService.submitFeedback(conversationId, messageId, owner, feedback);
	}

	public SseEmitter streamChat(UUID requestedConversationId, String message, String idempotencyKey, AiUser user) {
		SseEmitter emitter = new SseEmitter(requestDeadline.toMillis() + 5000L);
		executor.submit(() -> {
			try {
				ChatResult result = chat(requestedConversationId, message, idempotencyKey, user);
				String text = result.response() != null ? result.response() : "";
				// Stream in clean word/line chunks so clients receive progressive updates immediately
				int chunkSize = 48;
				for (int i = 0; i < text.length(); i += chunkSize) {
					String chunk = text.substring(i, Math.min(text.length(), i + chunkSize));
					emitter.send(SseEmitter.event().name("delta").data(chunk));
				}
				List<CitationDto> citations = result.citations() == null ? List.of() : result.citations().stream()
						.map(c -> new CitationDto(c.documentId(), c.documentCode(), c.title(), c.version(),
								c.sectionTitle(), c.pageNumber(), c.excerpt()))
						.toList();
				emitter.send(SseEmitter.event().name("done").data(
						new ChatResponse(result.conversationId(), text, result.timestamp(), citations)
				));
				emitter.complete();
			} catch (Exception ex) {
				try {
					emitter.send(SseEmitter.event().name("error").data(
							ex.getMessage() != null ? ex.getMessage() : "AI streaming failed."
					));
				} catch (Exception ignored) {
					// client disconnected
				}
				emitter.completeWithError(ex);
			}
		});
		return emitter;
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
}
