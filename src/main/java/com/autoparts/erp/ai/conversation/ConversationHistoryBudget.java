package com.autoparts.erp.ai.conversation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Applies a deterministic character budget to serialized conversation history.
 *
 * This is a character budget, not a model-token budget. It prevents unbounded
 * prompt growth while retaining the newest available context.
 */
@Component
public final class ConversationHistoryBudget {

    private static final int MINIMUM_BUDGET = 256;
    private static final int DEFAULT_MAX_CHARS = 12_000;
    private static final String TRUNCATION_MARKER =
            "[Earlier conversation context omitted]\n";

    private final int maxChars;

    public ConversationHistoryBudget(
            @Value("${app.ai.conversation-history.max-chars:12000}")
            int maxChars) {

        if (maxChars < MINIMUM_BUDGET) {
            throw new IllegalArgumentException(
                    "app.ai.conversation-history.max-chars must be at least "
                            + MINIMUM_BUDGET
            );
        }
        this.maxChars = maxChars;
    }

    /**
     * Returns the original history when it fits. Otherwise keeps the newest
     * suffix, preferring a line boundary so truncation is less likely to leave
     * a partial role header or line at the beginning.
     */
    public String trim(String history) {
        if (history == null || history.isBlank()) {
            return "";
        }

        if (history.length() <= maxChars) {
            return history;
        }

        int contentBudget = Math.max(
                1,
                maxChars - Math.min(TRUNCATION_MARKER.length(), maxChars / 4)
        );
        int start = Math.max(0, history.length() - contentBudget);

        // Prefer the next line boundary, but never discard more than 10% of
        // the configured budget while searching for a clean boundary.
        int boundary = history.indexOf('\n', start);
        int maximumBoundary = Math.min(
                history.length(),
                start + Math.max(1, contentBudget / 10)
        );

        if (boundary >= 0 && boundary <= maximumBoundary) {
            start = boundary + 1;
        }

        String suffix = history.substring(start);
        String result = TRUNCATION_MARKER + suffix;

        // Defensive final bound for unusually long marker/config combinations.
        if (result.length() > maxChars) {
            result = result.substring(result.length() - maxChars);
        }

        return result;
    }

    public int maxChars() {
        return maxChars;
    }
}
