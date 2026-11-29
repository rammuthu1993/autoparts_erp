package com.autoparts.erp.ai.runtime.plan;

import com.autoparts.erp.ai.runtime.tool.AiReadToolRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import java.util.stream.Collectors;

/** Uses the LLM only to propose a structured plan; proposed calls are untrusted. */
@Service
public class AiIntentPlanner {
    private final ChatClient chatClient;
    private final AiReadToolRegistry registry;

    public AiIntentPlanner(ChatClient.Builder builder, AiReadToolRegistry registry) {
        this.chatClient = builder.build();
        this.registry = registry;
    }

    public AiIntentPlan plan(String question, String conversationContext) {
        String capabilities = registry.all().stream()
                .map(t -> "- " + t.name() + ": " + t.description() + " Arguments: " + t.argumentSchema())
                .collect(Collectors.joining("\n"));
        String system = """
            You are the intent planner for a read-only Auto Parts ERP assistant.
            Return a structured AiIntentPlan only. Do not answer the user.
            You may select only the registered tools listed below. Never invent tool names.
            Never propose SQL, code, write operations, payments, posting, stock changes, or deletion.
            Use multiple tool calls when a question genuinely spans domains, up to eight calls.
            Set retrieveKnowledge=true for policy, SOP, manual, FAQ or workflow questions.
            Set generalConversation=true only for non-ERP general conversation that needs no ERP data.
            If a required entity, metric or date range is ambiguous, return no tool calls and ask one
            concise clarification question. Do not put hidden reasoning in the output.
            A request for transactional facts must use a tool; never answer such facts from memory.

            Registered read-only capabilities:
            %s
            """.formatted(capabilities);
        AiIntentPlan result = chatClient.prompt()
                .system(system)
                .user("Conversation context:\n" + safeContext(conversationContext)
                        + "\n\nUser question:\n" + question)
                .call()
                .entity(AiIntentPlan.class);
        if (result == null) throw new IllegalStateException("AI planner returned no structured plan");
        return result;
    }

    private String safeContext(String context) {
        if (context == null) return "(none)";
        return context.length() > 12_000 ? context.substring(context.length() - 12_000) : context;
    }
}
