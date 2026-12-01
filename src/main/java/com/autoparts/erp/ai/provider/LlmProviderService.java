package com.autoparts.erp.ai.provider;

import com.autoparts.erp.ai.resilience.AiResilienceService;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.function.BooleanSupplier;

/**
 * Single abstraction over the Spring AI ChatClient, protected by
 * centralized retry, backoff, and deadline enforcement.
 */
@Service
public class LlmProviderService {

    private final ChatClient chatClient;
    private final AiResilienceService resilience;

    public LlmProviderService(
            @Qualifier("erpChatClient") ChatClient chatClient,
            AiResilienceService resilience
    ) {
        this.chatClient = chatClient;
        this.resilience = resilience;
    }

    public String complete(
            String operationName,
            String systemPrompt,
            String userPrompt,
            BooleanSupplier cancelledCheck
    ) {
        return resilience.execute(
                operationName,
                () -> chatClient.prompt()
                        .system(systemPrompt)
                        .user(userPrompt)
                        .call()
                        .content(),
                cancelledCheck
        );
    }
}
