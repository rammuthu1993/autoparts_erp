package com.autoparts.erp.ai;

import com.autoparts.erp.ai.conversation.ConversationHistoryBudget;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConversationHistoryBudgetUnitTest {

    @Test
    void preservesNullBlankAndAlreadyBoundedHistory() {
        var budget = new ConversationHistoryBudget(256);
        assertEquals("", budget.trim(null));
        assertEquals("", budget.trim("  "));
        String history = "USER: hello";
        assertEquals(history, budget.trim(history));
    }

    @Test
    void keepsNewestContextAndRespectsConfiguredMaximum() {
        var budget = new ConversationHistoryBudget(256);
        String history = "old line\n".repeat(100) + "USER: newest question";
        String result = budget.trim(history);

        assertTrue(result.length() <= 256);
        assertTrue(result.contains("newest question"));
        assertTrue(result.contains("Earlier conversation context omitted"));
    }

    @Test
    void rejectsTooSmallBudget() {
        assertThrows(IllegalArgumentException.class,
                () -> new ConversationHistoryBudget(255));
    }
}
