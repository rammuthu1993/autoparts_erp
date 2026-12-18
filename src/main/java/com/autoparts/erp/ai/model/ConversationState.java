package com.autoparts.erp.ai.model;

import com.autoparts.erp.ai.enums.AnswerFocus;
import com.autoparts.erp.ai.enums.IntentType;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record ConversationState(
        String lastToolName,
        String lastDomain,
        String lastSearchTerm,
        LocalDate lastDateFrom,
        LocalDate lastDateTo,
        int lastLimit,
        String lastEntityToken,
        AnswerFocus lastAnswerFocus,
        String lastUserQuestion,
        String lastAssistantAnswer,
        IntentType lastIntent,
        List<String> lastEntityTokens,
        List<Map<String, Object>> lastResultRows
) {
    public ConversationState(
            String lastToolName,
            String lastDomain,
            String lastSearchTerm,
            LocalDate lastDateFrom,
            LocalDate lastDateTo,
            int lastLimit,
            String lastEntityToken
    ) {
        this(
                lastToolName,
                lastDomain,
                lastSearchTerm,
                lastDateFrom,
                lastDateTo,
                lastLimit,
                lastEntityToken,
                AnswerFocus.ENTITY_DETAILS,
                "",
                "",
                null,
                lastEntityToken != null && !lastEntityToken.isBlank() ? List.of(lastEntityToken) : List.of(),
                List.of()
        );
    }

    public static ConversationState empty() {
        return new ConversationState(null, null, "", null, null, 20, "");
    }
}
