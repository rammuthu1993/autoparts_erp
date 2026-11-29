package com.autoparts.erp.ai.runtime;

import com.autoparts.erp.ai.runtime.plan.AiIntentPlan;
import com.autoparts.erp.ai.runtime.plan.AiIntentPlanner;
import com.autoparts.erp.ai.runtime.rag.KnowledgeEvidence;
import com.autoparts.erp.ai.runtime.rag.PostgresKnowledgeRetriever;
import com.autoparts.erp.ai.runtime.tool.AiReadToolRegistry;
import com.autoparts.erp.ai.runtime.tool.AiToolResult;
import com.autoparts.erp.ai.security.ErpAiExecutionContext;
import com.autoparts.erp.ai.service.AiToolAuditService;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Deterministic orchestration: plan -> validate -> execute trusted tools -> retrieve RAG -> compose. */
@Service
public class AiChatOrchestrator {
    private final AiIntentPlanner planner;
    private final AiReadToolRegistry registry;
    private final PostgresKnowledgeRetriever knowledgeRetriever;
    private final AiGroundedResponseComposer composer;
    private final AiToolAuditService auditService;
    private final Map<UUID, UUID> activeRuns = new ConcurrentHashMap<>();
    private final Map<UUID, Thread> activeThreads = new ConcurrentHashMap<>();

    public AiChatOrchestrator(AiIntentPlanner planner, AiReadToolRegistry registry,
                              PostgresKnowledgeRetriever knowledgeRetriever,
                              AiGroundedResponseComposer composer,
                              AiToolAuditService auditService) {
        this.planner = planner;
        this.registry = registry;
        this.knowledgeRetriever = knowledgeRetriever;
        this.composer = composer;
        this.auditService = auditService;
    }

    public String answer(UUID runId, String question, String context, ErpAiExecutionContext executionContext) {
        if (executionContext == null) throw new SecurityException("Authenticated AI execution context is required");
        UUID conversationId = executionContext.conversationId();
        if (runId == null) throw new IllegalArgumentException("runId is required");
        if (activeRuns.putIfAbsent(conversationId, runId) != null) {
            throw new IllegalStateException("A response is already being generated for this conversation");
        }
        activeThreads.put(conversationId, Thread.currentThread());
        try {
        AiIntentPlan plan = planner.plan(question, context);
        if (plan.clarificationQuestion() != null && !plan.clarificationQuestion().isBlank()) {
            if (!plan.toolCalls().isEmpty()) throw new IllegalArgumentException("Clarification plans cannot execute tools");
            return plan.clarificationQuestion();
        }
        if (plan.generalConversation() && plan.toolCalls().isEmpty() && !plan.retrieveKnowledge()) {
            return composer.generalAnswer(question);
        }

        List<AiToolResult> results = new ArrayList<>();
        for (var call : plan.toolCalls()) {
            var tool = registry.require(call.toolName());
            // Tool implementation performs its own permission check immediately before querying.
            long started = System.nanoTime();
            try {
                AiToolResult result = tool.execute(call.arguments(), executionContext);
                results.add(result);
                auditService.record(executionContext, tool.name(), call.arguments().toString(), null, null,
                        null, result.rows(), result.successful() ? "SUCCESS" : "FAILED",
                        result.successful() ? null : result.summary(), (System.nanoTime() - started) / 1_000_000);
            } catch (RuntimeException failure) {
                auditService.record(executionContext, tool.name(), call.arguments().toString(), null, null,
                        null, null, "FAILED", "Tool execution failed", (System.nanoTime() - started) / 1_000_000);
                throw failure;
            }
        }
        List<KnowledgeEvidence> knowledge = plan.retrieveKnowledge()
                ? knowledgeRetriever.retrieve(question, executionContext, 6) : List.of();
        if (results.isEmpty() && knowledge.isEmpty() && plan.toolCalls().isEmpty()) {
            return "I could not identify a supported ERP operation or approved knowledge source for that question. Could you clarify what information you need?";
        }
        return composer.compose(question, List.copyOf(results), knowledge);
        } finally {
            activeThreads.remove(conversationId);
            activeRuns.remove(conversationId, runId);
        }
    }

    public Optional<UUID> cancel(UUID conversationId) {
        UUID runId = activeRuns.get(conversationId);
        Thread thread = activeThreads.get(conversationId);
        if (runId == null || thread == null) return Optional.empty();
        thread.interrupt();
        return Optional.of(runId);
    }
}
