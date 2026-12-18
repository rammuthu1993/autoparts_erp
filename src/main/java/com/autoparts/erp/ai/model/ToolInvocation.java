package com.autoparts.erp.ai.model;

import java.time.LocalDate;

public record ToolInvocation(
        String toolName,
        String searchTerm,
        LocalDate dateFrom,
        LocalDate dateTo,
        String paymentMethod,
        int limit
) {
}
