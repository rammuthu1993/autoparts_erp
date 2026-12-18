package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.model.AiUser;
import com.autoparts.erp.ai.model.ConversationState;
import com.autoparts.erp.ai.model.ExecutionOutcome;
import com.autoparts.erp.ai.model.OrchestratedResponse;
import com.autoparts.erp.ai.model.RagAnswer;
import com.autoparts.erp.ai.model.ToolInvocation;
import com.autoparts.erp.ai.model.ToolResult;
import com.autoparts.erp.ai.model.UnderstandingResult;
import com.autoparts.erp.ai.provider.LlmProviderService;
import com.autoparts.erp.ai.rag.RagService;
import com.autoparts.erp.ai.security.AiSecurityService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import com.autoparts.erp.ai.enums.BusinessIntent;
import com.autoparts.erp.ai.enums.IntentType;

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
    private final ObjectMapper objectMapper;
    private static final Logger log = LoggerFactory.getLogger(AiOrchestrator.class);

    public AiOrchestrator(
            AiSecurityService security,
            ConversationService conversationService,
            QuestionUnderstandingService understandingService,
            ToolSelectionService toolSelectionService,
            ToolExecutionService toolExecutionService,
            RagService ragService,
            LlmProviderService llmProvider,
            ResponseService responseService,
            ObjectMapper objectMapper
    ) {
        this.security = security;
        this.conversationService = conversationService;
        this.understandingService = understandingService;
        this.toolSelectionService = toolSelectionService;
        this.toolExecutionService = toolExecutionService;
        this.ragService = ragService;
        this.llmProvider = llmProvider;
        this.responseService = responseService;
        this.objectMapper = objectMapper;
    }

    public OrchestratedResponse handle(
            UUID conversationId,
            String question,
            AiUser user,
            BooleanSupplier cancelledCheck
    ) {
    	log.info("orchastrate");
    	String toolResults = "";
        if (security.isPromptInjection(question)) {
            return responseService.formatText(
                    "I cannot process that request because it appears to attempt bypassing system rules, "
                            + "accessing restricted credentials, or executing unauthorized commands."
            );
        }

        ConversationState state = conversationService.getState(conversationId);
        UnderstandingResult understanding = understandingService.understand(question, state);

        if (understanding.intent() == IntentType.UNSUPPORTED_WRITE) {
            return responseService.formatText(
                    "I only have read-only access to ERP data and cannot create, modify, or delete records."
            );
        }
        log.info("reach orch before prompt context");
        String promptContext = conversationId != null ? conversationService.buildPromptContext(conversationId) : "";
        log.info("intent"+understanding.intent());
        if (understanding.intent() == IntentType.DOCUMENT) {
            RagAnswer ragAnswer = ragService.answer(question, promptContext, user.authorities(), cancelledCheck);
            return responseService.formatRagAnswer(ragAnswer);
        }

        if (understanding.intent() == IntentType.BUSINESS) {
            List<ToolInvocation> invocations = toolSelectionService.selectTools(question, understanding, state);
            List<ExecutionOutcome> outcomes = toolExecutionService.executeAll(invocations, user, cancelledCheck);
            updateConversationMemory(conversationId, outcomes);
            return responseService.formatBusinessOutcomes(outcomes);
        }
        
        if(understanding.intent() == IntentType.GENERAL) {
        	List<ToolInvocation> invocations = toolSelectionService.selectTools(question, understanding, state);
        	List<ExecutionOutcome> outcomes = toolExecutionService.executeAll(invocations, user, cancelledCheck);
            updateConversationMemory(conversationId, outcomes);
            
			try {
				toolResults = objectMapper.writeValueAsString(outcomes.stream().map(ExecutionOutcome::result).toList());
			} catch (JsonProcessingException e) {
				throw new IllegalStateException("Failed to serialize ERP tool execution results", e);
			}
        }

//        String generalAnswer = llmProvider.complete(
//                "general_chat",
//                "You are a helpful, concise automotive parts ERP assistant. Never invent company records.",
//                (promptContext.isBlank() ? "" : "Conversation history:\n" + promptContext + "\n\n") + "User question:\n" + question,
//                cancelledCheck
//        );

		String generalAnswer = llmProvider.complete("general_chat", """
				You are a helpful, concise automotive parts ERP assistant.

				Instructions:

				1. GENERAL KNOWLEDGE:
				   - If no ERP tools were executed and the question is general knowledge,
				     answer using your general knowledge.

				2. ERP QUESTIONS:
				   - If ERP tools were executed, answer using their results.
				   - Never invent company records, sales figures, stock quantities,
				     customer details or financial information.
				   - If results are empty, explain that no matching records were found.
				   - If a tool failed, clearly explain the failure.
				   - Never present failed tool execution as successful data retrieval.

				3. CONVERSATION:
				   - Use conversation history for follow-up questions.
				   - Maintain context without unnecessarily repeating previous answers.

				4. RESPONSE:
				   - Be concise and professional.
				   - Format numerical results clearly.
				   - Never expose internal SQL queries or database credentials.
				""", """
				Conversation history:
				%s

				User question:
				%s

				ERP tool execution results:
				%s
				""".formatted(promptContext, question,
				toolResults.isEmpty() ? "No ERP tools were executed." : toolResults), cancelledCheck);
        return responseService.formatText(generalAnswer);
    }

    private void updateConversationMemory(UUID conversationId, List<ExecutionOutcome> outcomes) {
        if (conversationId == null || outcomes.isEmpty()) {
            return;
        }
        ExecutionOutcome lastSuccess = outcomes.stream()
                .filter(ExecutionOutcome::success)
                .reduce((first, second) -> second)
                .orElse(null);
        if (lastSuccess == null) {
            return;
        }
        ToolInvocation inv = lastSuccess.invocation();
        ToolResult res = lastSuccess.result();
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
