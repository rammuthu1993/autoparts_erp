package com.autoparts.erp.ai.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.autoparts.erp.ai.enums.ClassificationSource;
import com.autoparts.erp.ai.model.AiDomain;
import com.autoparts.erp.ai.model.AiIntentPlan;
import com.autoparts.erp.ai.model.AiOperation;
import com.autoparts.erp.ai.model.AiOperationResult;
import com.autoparts.erp.ai.security.ErpAiExecutionContext;

class BusinessAssistantEngineTest {

    @Test
    void executesValidatedBusinessOperationWithoutGraphRuntime() {
        AiRequestUnderstandingService understanding = mock(AiRequestUnderstandingService.class);
        AiOperationExecutor executor = mock(AiOperationExecutor.class);
        BusinessResponseFormatter formatter = new BusinessResponseFormatter();
        KnowledgeGroundedAnswerService knowledge = mock(KnowledgeGroundedAnswerService.class);
        BusinessDateRangeResolver dates = new BusinessDateRangeResolver("Asia/Kolkata", 4);
        AiIntentPlanValidator validator = new AiIntentPlanValidator();

        UUID conversationId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        ErpAiExecutionContext context = ErpAiExecutionContext.create(
                conversationId, "unit-test-user", Set.of("ROLE_ADMIN"));

        AiIntentPlan plan = new AiIntentPlan(
                AiDomain.SUPPLIER, AiOperation.SUPPLIER_COUNT, "How many suppliers?", "",
                List.of(), null, null, null, null, List.of(), Map.of(),
                null, null, null, List.of(), false,
                ClassificationSource.DETERMINISTIC, 1.0, false, null, null);

        when(understanding.understand(eq("How many suppliers?"), anyList(), eq(conversationId), eq(context)))
                .thenReturn(plan);
        when(executor.execute(plan, context))
                .thenReturn(AiOperationResult.success(AiOperation.SUPPLIER_COUNT, 12L));

        BusinessAssistantEngine engine = new BusinessAssistantEngine(
                understanding, executor, formatter, knowledge, dates, validator, Duration.ofSeconds(5));
        try {
            String response = engine.execute(conversationId, runId, "How many suppliers?", List.of(), context);
            assertTrue(response.contains("Total suppliers: 12"));
            verify(executor).execute(plan, context);
        } finally {
            engine.shutdown();
        }
    }
}
