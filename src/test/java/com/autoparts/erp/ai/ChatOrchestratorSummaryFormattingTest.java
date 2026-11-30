package com.autoparts.erp.ai;

import com.autoparts.erp.ai.application.ChatOrchestrator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatOrchestratorSummaryFormattingTest {

    @Test
    void formatsVerifiedSalesSummaryWithoutCallingAnswerProvider() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("invoice_count", 8L);
        row.put("sales_total", new BigDecimal("12500.00"));
        row.put("discount_total", new BigDecimal("250.00"));
        row.put("tax_total", new BigDecimal("1900.00"));
        row.put("paid_total", new BigDecimal("10000.00"));
        row.put("receivable_balance", new BigDecimal("2500.00"));

        String answer = ChatOrchestrator.formatVerifiedSummary("Sales summary", row);

        assertTrue(answer.contains("**Sales summary**"));
        assertTrue(answer.contains("Invoice count: 8"));
        assertTrue(answer.contains("Sales total: 12500"));
        assertTrue(answer.contains("Discount total: 250"));
        assertTrue(answer.contains("Receivable balance: 2500"));
    }
}
