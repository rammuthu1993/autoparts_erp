package com.autoparts.erp.ai;

import com.autoparts.erp.ai.intelligence.IntentKind;
import com.autoparts.erp.ai.intelligence.IntentPlan;
import com.autoparts.erp.ai.intelligence.IntentUnderstandingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class IntentUnderstandingCurrentDomainTest {

    private final IntentUnderstandingService service = new IntentUnderstandingService(
            mock(ChatClient.class), new ObjectMapper());

    @Test
    void recognizesPluralSupplierQuestionDespitePreviousProductContext() {
        IntentPlan plan = service.understand("how many suppliers available?", """
                USER: Show the current stock of GAP-000003
                ASSISTANT: Brake shoe (GAP-000003), available stock 49 PCS
                """);

        assertThat(plan.kind()).isEqualTo(IntentKind.ERP_DATA);
    }

    @Test
    void recognizesIndependentQuestionsAcrossErpDomains() {
        String[] questions = {
                "how many customers available?",
                "show purchase invoices this month",
                "show sales returns",
                "list product categories",
                "show inventory movements",
                "how much expenses this month?",
                "show cash register status",
                "list tax rates",
                "show employee roles",
                "show warehouse stock",
                "show outstanding receivables",
                "show bank payments",
                "show audit logs"
        };

        for (String question : questions) {
            assertThat(service.understand(question,
                    "USER: Show current stock of GAP-000003").kind())
                    .as("current question should be classified independently: %s", question)
                    .isEqualTo(IntentKind.ERP_DATA);
        }
    }

    @Test
    void doesNotTreatOrdinaryFollowUpAsNewErpDomain() {
        assertThat(service.understand("tell me more", "USER: Hello").kind())
                .isEqualTo(IntentKind.GENERAL);
    }
}
