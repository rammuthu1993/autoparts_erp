package com.autoparts.erp.ai.service;

import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Understands the user's intent, detects whether the question is a follow-up
 * to the previous conversation turn or an independent new question, and identifies
 * explicit entity tokens and domains.
 */
@Service
public class QuestionUnderstandingService {

    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile(
            "(?i)\\b(?=[A-Z0-9_-]*\\d)(?:PUR|INV|PO|SO|CUS|SUP|GAP|PART|SKU|[A-Z]{2,5})[-_]?[A-Z0-9_-]*\\d[A-Z0-9_-]*\\b"
    );
    private static final Pattern DESTRUCTIVE_VERB = Pattern.compile(
            "(?i)\\b(delete|drop|truncate|insert|update|modify|remove|alter|create\\s+table)\\b"
    );
    private static final Pattern ANAPHORA_PATTERN = Pattern.compile(
            "(?i)\\b(that|those|them|their|theirs|its|it|this|same|previous|above|these)\\b"
    );

    public UnderstandingResult understand(String question, ConversationService.ConversationState state) {
        String q = question == null ? "" : question.trim();
        String lower = q.toLowerCase(Locale.ROOT);

        if (DESTRUCTIVE_VERB.matcher(lower).find()) {
            return new UnderstandingResult(IntentType.UNSUPPORTED_WRITE, null, false, "");
        }

        String explicitDomain = detectDomain(lower);
        String explicitIdentifier = extractIdentifier(q);
        boolean hasAnaphora = ANAPHORA_PATTERN.matcher(lower).find();

        // A question is a follow-up ONLY if:
        // 1. Prior state exists, AND
        // 2. Either it uses anaphoric references ("their", "those", "this", "same")
        //    OR it has no explicit new domain (e.g., "what about last month?", "only top 3", "include phone")
        //    OR it explicitly stays in the same domain while modifying date/limit/details.
        boolean hasPrior = state != null && state.lastToolName() != null;
        boolean sameOrNoDomain = explicitDomain == null || explicitDomain.equals(state != null ? state.lastDomain() : null);
        boolean isFollowUp = hasPrior
                && explicitIdentifier.isEmpty()
                && (hasAnaphora || (explicitDomain == null && isFollowUpPhrase(lower)) || (sameOrNoDomain && isFollowUpPhrase(lower)));

        if (isDocumentQuestion(lower) && explicitDomain == null) {
            return new UnderstandingResult(IntentType.DOCUMENT, "DOCUMENT", isFollowUp, explicitIdentifier);
        }

        if (explicitDomain != null || isFollowUp || !explicitIdentifier.isEmpty()) {
            String effectiveDomain = explicitDomain != null
                    ? explicitDomain
                    : (state != null ? state.lastDomain() : null);
            return new UnderstandingResult(IntentType.BUSINESS, effectiveDomain, isFollowUp, explicitIdentifier);
        }

        return new UnderstandingResult(IntentType.GENERAL, null, false, "");
    }

    private static boolean isDocumentQuestion(String lower) {
        return containsAny(lower,
                "policy", "policies", "sop", "manual", "guideline", "procedure",
                "warranty", "return policy", "refund policy", "company rule", "handbook");
    }

    private static boolean isFollowUpPhrase(String lower) {
        return containsAny(lower,
                "last month", "this month", "last week", "this week", "today", "yesterday",
                "compare", "what about", "how about", "only ", "top ", "limit",
                "include ", "also show", "phone", "discount", "tax", "details");
    }

    public static String detectDomain(String lower) {
        if (containsAny(lower, "ledger", "statement", "account statement")) return "LEDGER";
        if (containsAny(lower, "customer", "customers", "receivable")) return "CUSTOMER";
        if (containsAny(lower, "supplier", "suppliers", "vendor")) return "SUPPLIER";
        if (containsAny(lower, "purchase", "purchases", "procurement", "purchase order", "pur-")) return "PURCHASE";
        if (containsAny(lower, "sales", "sale", "revenue", "turnover", "invoice", "invoices", "refund", "cancellation", "inv-")) return "SALES";
        if (containsAny(lower, "expense", "expenses")) return "EXPENSE";
        if (containsAny(lower, "cash register", "cash session", "daily closing", "day closing", "end of day")) return "CASH";
        if (containsAny(lower, "gst", "tax rate", "tax setup", "tax configuration")) return "TAX";
        if (containsAny(lower, "analytics", "report", "dashboard", "kpi", "overview")) return "REPORTS";
        if (containsAny(lower, "audit", "activity log")) return "AUDIT";
        if (containsAny(lower, "role", "roles", "permission", "permissions", "settings")) return "ADMIN";
        if (containsAny(lower, "product", "products", "part number", "partnumber", "part no", "sku", "stock", "inventory", "brand", "brands", "category", "categories", "item", "items")) {
            return "PRODUCT";
        }
        return null;
    }

    public static String extractIdentifier(String question) {
        if (question == null) {
            return "";
        }
        Matcher m = IDENTIFIER_PATTERN.matcher(question);
        return m.find() ? m.group() : "";
    }

    private static boolean containsAny(String value, String... terms) {
        for (String term : terms) {
            if (value.contains(term)) {
                return true;
            }
        }
        return false;
    }

    public enum IntentType {
        GENERAL,
        BUSINESS,
        DOCUMENT,
        UNSUPPORTED_WRITE
    }

    public record UnderstandingResult(
            IntentType intent,
            String domain,
            boolean followUp,
            String explicitIdentifier
    ) {
    }
}
