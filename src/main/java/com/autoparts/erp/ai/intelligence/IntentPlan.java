package com.autoparts.erp.ai.intelligence;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable, normalized result of intent classification.
 */
public record IntentPlan(
        IntentKind kind,
        String summary,
        List<String> requestedDomains,
        String clarificationQuestion
) {
    private static final int MAX_SUMMARY_LENGTH = 500;
    private static final int MAX_DOMAIN_LENGTH = 40;
    private static final int MAX_DOMAINS = 5;
    private static final int MAX_CLARIFICATION_LENGTH = 500;

    public IntentPlan {
        kind = Objects.requireNonNullElse(kind, IntentKind.GENERAL);
        summary = normalize(summary, MAX_SUMMARY_LENGTH);
        requestedDomains = normalizeDomains(requestedDomains);
        clarificationQuestion = normalize(clarificationQuestion, MAX_CLARIFICATION_LENGTH);
    }

    private static List<String> normalizeDomains(List<String> domains) {
        if (domains == null || domains.isEmpty()) {
            return List.of();
        }

        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String domain : domains) {
            String value = normalize(domain, MAX_DOMAIN_LENGTH)
                    .toLowerCase(Locale.ROOT);
            if (!value.isBlank()) {
                normalized.add(value);
            }
            if (normalized.size() == MAX_DOMAINS) {
                break;
            }
        }
        return List.copyOf(new ArrayList<>(normalized));
    }

    private static String normalize(String value, int maxLength) {
        if (value == null) {
            return "";
        }

        String normalized = value.strip();
        return normalized.length() <= maxLength
                ? normalized
                : normalized.substring(0, maxLength);
    }
}
