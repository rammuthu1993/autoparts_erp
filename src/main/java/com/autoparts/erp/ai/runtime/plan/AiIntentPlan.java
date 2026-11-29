package com.autoparts.erp.ai.runtime.plan;

import java.util.List;

/** Structured, untrusted model output. It is validated before any tool can execute. */
public record AiIntentPlan(
        List<AiToolCall> toolCalls,
        boolean retrieveKnowledge,
        boolean generalConversation,
        String clarificationQuestion,
        String reasoningSummary) {
    public AiIntentPlan {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        if (toolCalls.size() > 8) {
            throw new IllegalArgumentException("A plan may contain at most eight tool calls");
        }
        if (clarificationQuestion != null && clarificationQuestion.length() > 500) {
            throw new IllegalArgumentException("Clarification question is too long");
        }
        // Internal reasoning must never be returned to a user or persisted as a response.
        reasoningSummary = null;
    }
}
