package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.provider.LlmProviderService;
import com.autoparts.erp.ai.rag.RagService;
import com.autoparts.erp.ai.security.AiSecurityService;
import com.autoparts.erp.ai.tools.BusinessTools;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Single central orchestrator coordinating general questions, ERP business
 * questions, multi-tool queries, RAG document questions, and contextual follow-ups.
 */
@Service
public class AiOrchestrator {

    private final AiSecurityService security;
    private final ConversationService conversationService;
    private final QuestionUnderstandingService understandingService;
    private final ToolSelectionService toolSelectionService;
    private final ToolExecutionService toolExecutionService;
    private final RagService ragService;
    private final LlmProviderService llmProvider;
    private final ResponseService responseService;

    public AiOrchestrator(
            AiSecurityService security,
            ConversationService conversationService,
            QuestionUnderstandingService understandingService,
            ToolSelectionService toolSelectionService,
            ToolExecutionService toolExecutionService,
            RagService ragService,
            LlmProviderService llmProvider,
            ResponseService responseService
    ) {
        this.security = security;
        this.conversationService = conversationService;
        this.understandingService = understandingService;
        this.toolSelectionService = toolSelectionService;
        this.toolExecutionService = toolExecutionService;
        this.ragService = ragService;
        this.llmProvider = llmProvider;
        this.responseService = responseService;
    }

    public ResponseService.OrchestratedResponse handle(
            UUID conversationId,
            String question,
            AiSecurityService.AiUser user,
            BooleanSupplier cancelledCheck
    ) {
        if (security.isPromptInjection(question)) {
            return responseService.formatText(
                    "I cannot process that request because it appears to attempt bypassing system rules, "
                            + "accessing restricted credentials, or executing unauthorized commands."
            );
        }

        ConversationService.ConversationState state = conversationService.getState(conversationId);
        QuestionUnderstandingService.UnderstandingResult understanding = understandingService.understand(question, state);

        if (understanding.intent() == QuestionUnderstandingService.IntentType.UNSUPPORTED_WRITE) {
            return responseService.formatText(
                    "I only have read-only access to ERP data and cannot create, modify, or delete records."
            );
        }

        String promptContext = conversationId != null ? conversationService.buildPromptContext(conversationId) : "";

        if (understanding.intent() == QuestionUnderstandingService.IntentType.DOCUMENT) {
            RagService.RagAnswer ragAnswer = ragService.answer(question, promptContext, user.authorities(), cancelledCheck);
            return responseService.formatRagAnswer(ragAnswer);
        }

        if (understanding.intent() == QuestionUnderstandingService.IntentType.BUSINESS) {
            List<BusinessTools.ToolInvocation> invocations = toolSelectionService.selectTools(question, understanding, state);
            List<ToolExecutionService.ExecutionOutcome> outcomes = toolExecutionService.executeAll(invocations, user, cancelledCheck);
            updateConversationMemory(conversationId, outcomes);
            return responseService.formatBusinessOutcomes(outcomes);
        }

        String generalAnswer = llmProvider.complete(
                "general_chat",
                "You are a helpful, concise automotive parts ERP assistant. Never invent company records.",
                (promptContext.isBlank() ? "" : "Conversation history:\n" + promptContext + "\n\n") + "User question:\n" + question,
                cancelledCheck
        );
        return responseService.formatText(generalAnswer);
    }

    private void updateConversationMemory(UUID conversationId, List<ToolExecutionService.ExecutionOutcome> outcomes) {
        if (conversationId == null || outcomes.isEmpty()) {
            return;
        }
        ToolExecutionService.ExecutionOutcome lastSuccess = outcomes.stream()
                .filter(ToolExecutionService.ExecutionOutcome::success)
                .reduce((first, second) -> second)
                .orElse(null);
        if (lastSuccess == null) {
            return;
        }
        BusinessTools.ToolInvocation inv = lastSuccess.invocation();
        BusinessTools.ToolResult res = lastSuccess.result();
        String entityToken = extractPrimaryEntityToken(res.rows(), inv.searchTerm());
        conversationService.updateState(
                conversationId,
                res.toolName(),
                res.domain(),
                inv.searchTerm(),
                inv.dateFrom(),
                inv.dateTo(),
                inv.limit(),
                entityToken
        );
    }

    private static String extractPrimaryEntityToken(List<Map<String, Object>> rows, String fallback) {
        if (rows == null || rows.isEmpty()) {
            return fallback == null ? "" : fallback;
        }
        Map<String, Object> first = rows.get(0);
        for (String key : List.of("product_code", "part_no", "purchase_number", "invoice_number", "customer_code", "supplier_code")) {
            Object val = first.get(key);
            if (val != null && !String.valueOf(val).isBlank()) {
                return String.valueOf(val).trim();
            }
        }
        return fallback == null ? "" : fallback;
    }
}
