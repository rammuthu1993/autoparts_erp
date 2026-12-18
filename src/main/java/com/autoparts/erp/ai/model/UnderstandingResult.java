package com.autoparts.erp.ai.model;

import com.autoparts.erp.ai.enums.AnswerFocus;
import com.autoparts.erp.ai.enums.BusinessIntent;
import com.autoparts.erp.ai.enums.IntentType;

public record UnderstandingResult(
        IntentType intent,
        BusinessIntent businessIntent,
        String domain,
        String metric,
        String rankingDirection,
        boolean followUp,
        boolean comparisonRequested,
        String explicitIdentifier,
        AnswerFocus answerFocus
) {
    public UnderstandingResult(
            IntentType intent,
            BusinessIntent businessIntent,
            String domain,
            String metric,
            String rankingDirection,
            boolean followUp,
            boolean comparisonRequested,
            String explicitIdentifier
    ) {
        this(intent, businessIntent, domain, metric, rankingDirection, followUp, comparisonRequested, explicitIdentifier, AnswerFocus.ENTITY_DETAILS);
    }
}
