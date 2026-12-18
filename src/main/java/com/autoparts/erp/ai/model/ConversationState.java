package com.autoparts.erp.ai.model;

import java.time.LocalDate;

public record ConversationState(
        String lastToolName,
        String lastDomain,
        String lastSearchTerm,
        LocalDate lastDateFrom,
        LocalDate lastDateTo,
        int lastLimit,
        String lastEntityToken
) {
    public static ConversationState empty() {
        return new ConversationState(null, null, "", null, null, 20, "");
    }
}
