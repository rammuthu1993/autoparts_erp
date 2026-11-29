package com.autoparts.erp.ai.service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.autoparts.erp.ai.exception.AiAgentExecutionTimeoutException;
import com.autoparts.erp.ai.exception.AiExecutionInProgressException;
import java.util.concurrent.CancellationException;
import com.autoparts.erp.ai.model.AiIntentPlan;
import com.autoparts.erp.ai.model.AiOperation;
import com.autoparts.erp.ai.model.AiOperationResult;
import com.autoparts.erp.ai.security.ErpAiExecutionContext;

/**
 * Lightweight synchronous Spring AI orchestration. No graph framework is used.
 * Understanding -> validation -> deterministic tool execution -> formatting.
 */
@Service
public class BusinessAssistantEngine {

    private static final Logger log = LoggerFactory.getLogger(BusinessAssistantEngine.class);

    private record ActiveRun(UUID runId, Thread thread, AtomicBoolean timedOut) {}
    private final Map<UUID, ActiveRun> activeRuns = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "erp-ai-timeout");
        t.setDaemon(true);
        return t;
    });

    private final AiRequestUnderstandingService understandingService;
    private final AiOperationExecutor operationExecutor;
    private final BusinessResponseFormatter responseFormatter;
    private final KnowledgeGroundedAnswerService knowledgeService;
    private final BusinessDateRangeResolver dateRangeResolver;
    private final AiIntentPlanValidator planValidator;
    private final Duration timeout;

    public BusinessAssistantEngine(
            AiRequestUnderstandingService understandingService,
            AiOperationExecutor operationExecutor,
            BusinessResponseFormatter responseFormatter,
            KnowledgeGroundedAnswerService knowledgeService,
            BusinessDateRangeResolver dateRangeResolver,
            AiIntentPlanValidator planValidator,
            @Value("${ai.agent.execution-timeout:60s}") Duration timeout) {
        this.understandingService = understandingService;
        this.operationExecutor = operationExecutor;
        this.responseFormatter = responseFormatter;
        this.knowledgeService = knowledgeService;
        this.dateRangeResolver = dateRangeResolver;
        this.planValidator = planValidator;
        this.timeout = timeout;
    }

    public String execute(UUID conversationId, UUID runId, String question,
            List<Map<String, String>> history, ErpAiExecutionContext context) {
        if (context == null) {
            throw new SecurityException("Authenticated ERP execution context is required.");
        }
        if (!conversationId.equals(context.conversationId())) {
            throw new SecurityException("Conversation execution context mismatch.");
        }

        ActiveRun active = new ActiveRun(runId, Thread.currentThread(), new AtomicBoolean(false));
        if (activeRuns.putIfAbsent(conversationId, active) != null) {
            throw new AiExecutionInProgressException("An AI request is already running for this conversation.");
        }
        ScheduledFuture<?> timeoutTask = scheduler.schedule(() -> {
            active.timedOut().set(true);
            active.thread().interrupt();
        }, Math.max(1L, timeout.toMillis()), TimeUnit.MILLISECONDS);

        try {
            List<Map<String, String>> safeHistory = history == null ? List.of()
                    : history.stream()
                        .filter(row -> !("USER".equalsIgnoreCase(row.get("role"))
                                && question.equals(row.get("content"))))
                        .toList();
            AiIntentPlan plan = understandingService.understand(
                    question, safeHistory, conversationId, context);

            if (plan == null) {
                return "I could not understand that request. Please rephrase your business question.";
            }
            log.info("AI business plan resolved: conversation={}, domain={}, operation={}, source={}, followUp={}, multiIntent={}",
                    conversationId, plan.domain(), plan.operation(), plan.source(), plan.followUp(), plan.isMultiIntent());
            if (plan.requiresClarification()) {
                return StringUtils.hasText(plan.clarificationMessage())
                        ? plan.clarificationMessage()
                        : "Please provide a little more information so I can answer accurately.";
            }
            if (plan.operation() == AiOperation.UNSUPPORTED) {
                return "I can only retrieve ERP information and answer questions. I cannot create, update, delete, post, open or close ERP records.";
            }
            if (plan.operation() == AiOperation.KNOWLEDGE_QUERY) {
                return answerKnowledge(question, context);
            }
            if (plan.operation() == AiOperation.GENERAL) {
                return "I could not confidently map this question to an available ERP business operation. Please include the business area (sales, purchase, inventory, customer, supplier, payment or expense) and the metric or record you want.";
            }

            if (plan.startDate() == null || plan.endDate() == null) {
                var resolvedRange = dateRangeResolver.resolve(question);
                if (resolvedRange.isPresent()) {
                    var range = resolvedRange.get();
                    plan = copyWithDates(plan, range.startDate().toString(), range.endDate().toString());
                }
            }

            AiOperationResult result = operationExecutor.execute(plan, context);
            if (active.timedOut().get()) {
                throw new AiAgentExecutionTimeoutException("AI business query exceeded the configured execution timeout.");
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new CancellationException("AI business query was cancelled.");
            }
            String primary = responseFormatter.format(plan, result);

            // Execute an explicitly planned second operation only when the planner marked it.
            if (plan.isMultiIntent() && StringUtils.hasText(plan.secondaryIntent())) {
                AiOperation secondOperation = AiOperation.fromIntent(plan.secondaryIntent());
                if (secondOperation != AiOperation.GENERAL
                        && secondOperation != AiOperation.UNSUPPORTED
                        && secondOperation != AiOperation.CLARIFICATION
                        && secondOperation != plan.operation()) {
                    AiIntentPlan secondPlan = planValidator.validate(copyWithOperation(plan, secondOperation));
                    if (secondPlan.requiresClarification()) {
                        return primary + "\\n\\nFor the additional request: " + secondPlan.clarificationMessage();
                    }
                    AiOperationResult secondResult = operationExecutor.execute(secondPlan, context);
                    return primary + "\n\nAdditional requested result:\n"
                            + responseFormatter.format(secondPlan, secondResult);
                }
            }
            return primary;
        } catch (RuntimeException ex) {
            if (active.timedOut().get()) {
                throw new AiAgentExecutionTimeoutException("AI business query exceeded the configured execution timeout.", ex);
            }
            throw ex;
        } finally {
            timeoutTask.cancel(false);
            activeRuns.remove(conversationId, active);
            // Clear the interrupt before the servlet thread is returned to the pool.
            Thread.interrupted();
        }
    }

    private String answerKnowledge(String question, ErpAiExecutionContext context) {
        if (knowledgeService == null) {
            return "The ERP knowledge base is not available right now.";
        }
        var chunks = knowledgeService.retrieve(question, context);
        if (chunks == null || chunks.isEmpty()) {
            return "I could not find an approved ERP policy or document that answers this question.";
        }
        var generated = knowledgeService.generateGroundedResponse(question, chunks, false, null, null, 1024);
        return StringUtils.hasText(generated.response())
                ? knowledgeService.validateCitations(
                    generated.response(), chunks, false, null, question, question)
                : "I found relevant documents but could not generate a verified answer.";
    }

    private AiIntentPlan copyWithDates(AiIntentPlan p, String startDate, String endDate) {
        return new AiIntentPlan(
                p.domain(), p.operation(), p.originalMessage(), p.normalizedQuery(), p.entityReferences(),
                p.productCode(), p.partNumber(), p.customerIdentifier(), p.supplierIdentifier(),
                p.requestedFields(), p.filters(), startDate, endDate, p.limit(),
                p.missingParameters(), p.followUp(), p.source(), p.confidence(),
                p.isMultiIntent(), p.secondaryIntent(), p.clarificationMessage());
    }

    private AiIntentPlan copyWithOperation(AiIntentPlan p, AiOperation op) {
        return new AiIntentPlan(
                p.domain(), op, p.originalMessage(), p.normalizedQuery(), p.entityReferences(),
                p.productCode(), p.partNumber(), p.customerIdentifier(), p.supplierIdentifier(),
                p.requestedFields(), p.filters(), p.startDate(), p.endDate(), p.limit(),
                p.missingParameters(), p.followUp(), p.source(), p.confidence(),
                false, null, p.clarificationMessage());
    }

    public Optional<UUID> cancel(UUID conversationId) {
        ActiveRun active = activeRuns.get(conversationId);
        if (active == null) return Optional.empty();
        active.thread().interrupt();
        return Optional.of(active.runId());
    }

    @jakarta.annotation.PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
        activeRuns.values().forEach(run -> run.thread().interrupt());
        activeRuns.clear();
    }
}
