package com.autoparts.erp.ai.service;

import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Understands natural-language ERP questions dynamically by extracting logical
 * business intent, domain, requested metric, ranking direction, comparison flag,
 * explicit entity identifiers, and whether the question is a contextual follow-up.
 */
@Service
public class QuestionUnderstandingService {

    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile(
            "(?i)\\b(?=[A-Z0-9_-]*\\d)(?:PUR|INV|PO|SO|CUS|SUP|GAP|PART|SKU|BP|[A-Z]{2,5})[-_]?[A-Z0-9_-]*\\d[A-Z0-9_-]*\\b"
    );
    private static final Pattern DESTRUCTIVE_VERB = Pattern.compile(
            "(?i)\\b(delete|drop|truncate|insert|update|modify|remove|alter|create\\s+table)\\b"
    );
    private static final Pattern ANAPHORA_PATTERN = Pattern.compile(
            "(?i)\\b(that|those|them|their|theirs|its|it|this|same|previous|above|these|ones|both)\\b"
    );

    public UnderstandingResult understand(String question, ConversationService.ConversationState state) {
        String q = question == null ? "" : question.trim();
        String lower = q.toLowerCase(Locale.ROOT);

        if (DESTRUCTIVE_VERB.matcher(lower).find()) {
            return new UnderstandingResult(
                    IntentType.UNSUPPORTED_WRITE, BusinessIntent.GENERAL_QUESTION,
                    null, null, null, false, false, ""
            );
        }

        String explicitDomain = detectDomain(lower);
        String explicitIdentifier = extractIdentifier(q);
        boolean hasAnaphora = ANAPHORA_PATTERN.matcher(lower).find();
        boolean comparisonRequested = containsAny(lower, "compare", " vs ", "versus", "growth");

        boolean hasPrior = state != null && state.lastToolName() != null;
        boolean sameOrNoDomain = explicitDomain == null || explicitDomain.equals(state != null ? state.lastDomain() : null);
        boolean isFollowUp = hasPrior
                && explicitIdentifier.isEmpty()
                && (hasAnaphora || (explicitDomain == null && isFollowUpPhrase(lower)) || (sameOrNoDomain && isFollowUpPhrase(lower)));

        if (isDocumentQuestion(lower) && explicitDomain == null) {
            return new UnderstandingResult(
                    IntentType.DOCUMENT, BusinessIntent.DOCUMENT_KNOWLEDGE,
                    "DOCUMENT", null, null, isFollowUp, false, explicitIdentifier
            );
        }

        String effectiveDomain = explicitDomain != null
                ? explicitDomain
                : (isFollowUp && state != null ? state.lastDomain() : null);
        String metric = detectMetric(lower, effectiveDomain);
        String rankingDirection = detectRankingDirection(lower);
        BusinessIntent businessIntent = classifyBusinessIntent(lower, effectiveDomain, metric, rankingDirection, comparisonRequested, isFollowUp, explicitIdentifier);

        if (effectiveDomain != null || isFollowUp || !explicitIdentifier.isEmpty() || comparisonRequested) {
            return new UnderstandingResult(
                    IntentType.BUSINESS, businessIntent, effectiveDomain,
                    metric, rankingDirection, isFollowUp, comparisonRequested, explicitIdentifier
            );
        }

        return new UnderstandingResult(
                IntentType.GENERAL, BusinessIntent.GENERAL_QUESTION,
                null, null, null, false, false, ""
        );
    }

    private static BusinessIntent classifyBusinessIntent(
            String lower,
            String domain,
            String metric,
            String rankingDirection,
            boolean comparisonRequested,
            boolean isFollowUp,
            String explicitIdentifier
    ) {
        if (isFollowUp && containsAny(lower, "what about", "how about", "only ", "compare both")) {
            return comparisonRequested ? BusinessIntent.COMPARISON : BusinessIntent.FOLLOW_UP;
        }
        if (comparisonRequested) return BusinessIntent.COMPARISON;
        if ("LEDGER".equals(domain)) return BusinessIntent.LEDGER_LOOKUP;
        if (containsAny(lower, "trend", "by month", "which month", "monthly")) return BusinessIntent.TREND_ANALYSIS;
        if (containsAny(lower, "outstanding", "balance", "owe", "owed", "receivable", "payable", "unpaid")) return BusinessIntent.BALANCE_ANALYSIS;
        if (rankingDirection != null || containsAny(lower, "buys more", "buy more", "buys the most", "bought the most",
                "sell the most", "sells the most", "selling more", "biggest", "top ", "highest", "most ")) {
            return BusinessIntent.RANKING;
        }
        if (containsAny(lower, "how many", "total ", "count", "number of", "no of")) return BusinessIntent.COUNT;
        if (containsAny(lower, "average", "avg", "sum ", "valuation")) return BusinessIntent.AGGREGATION;
        if (!explicitIdentifier.isEmpty() && !containsAny(lower, "stock", "balance", "ledger")) return BusinessIntent.DETAIL_LOOKUP;
        if (containsAny(lower, "summary", "overview", "today", "yesterday", "this week", "this month", "this year")) return BusinessIntent.SUMMARY;
        return BusinessIntent.MASTER_SEARCH;
    }

    private static String detectMetric(String lower, String domain) {
        if (containsAny(lower, "unit", "units", "quantity", "most sold", "sell the most", "sells the most", "selling more", "purchase quantity")) {
            return "QUANTITY";
        }
        if (containsAny(lower, "outstanding", "balance", "owe", "owed", "receivable", "payable", "due")) {
            return "OUTSTANDING_BALANCE";
        }
        if (containsAny(lower, "revenue", "sales value", "buys more", "buy more", "buys the most", "bought the most", "biggest customer", "highest-value")) {
            return "SALES_VALUE";
        }
        if (containsAny(lower, "purchase value", "purchase volume", "purchase from")) {
            return "PURCHASE_VALUE";
        }
        if (containsAny(lower, "stock value", "valuation")) {
            return "STOCK_VALUE";
        }
        if (containsAny(lower, "how many", "count", "number of")) {
            return "COUNT";
        }
        if ("EXPENSE".equals(domain)) {
            return "EXPENSE_AMOUNT";
        }
        return null;
    }

    private static String detectRankingDirection(String lower) {
        if (containsAny(lower, "lowest", "least", "slow-moving", "no sales", "not purchased")) {
            return "ASC";
        }
        if (containsAny(lower, "highest", "most", "biggest", "largest", "top ", "best", "buys more", "buy more", "selling more")) {
            return "DESC";
        }
        return null;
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
                "include ", "also show", "phone", "contact", "discount", "tax", "details",
                "price history", "received", "paid", "outstanding", "balance", "difference",
                "movements", "applied", "products were sold", "products were purchased",
                "which category", "highest spending", "current stock", "use this rate",
                "sell the most", "sells the most", "both");
    }

    public static String detectDomain(String lower) {
        if (containsAny(lower, "ledger", "statement", "account statement")) return "LEDGER";
        if (containsAny(lower, "customer", "customers", "receivable", "owe us")) return "CUSTOMER";
        if (containsAny(lower, "supplier", "suppliers", "vendor")) return "SUPPLIER";
        if (containsAny(lower, "purchase", "purchases", "procurement", "purchase order", "pur-")) return "PURCHASE";
        if (containsAny(lower, "sales", "sale", "revenue", "turnover", "invoice", "invoices", "refund", "cancellation", "inv-")) return "SALES";
        if (containsAny(lower, "expense", "expenses")) return "EXPENSE";
        if (containsAny(lower, "cash register", "cash session", "cash movement", "cash in", "cash out", "daily closing", "day closing", "end of day")) return "CASH";
        if (containsAny(lower, "gst", "tax rate", "tax setup", "tax configuration", "tax mapping", "hsn")) return "TAX";
        if (containsAny(lower, "analytics", "report", "dashboard", "kpi", "overview", "business health")) return "REPORTS";
        if (containsAny(lower, "audit", "activity log")) return "AUDIT";
        if (containsAny(lower, "user", "users", "role", "roles", "permission", "permissions", "settings")) return "ADMIN";
        if (containsAny(lower, "product", "products", "part number", "partnumber", "part no", "sku", "stock", "inventory", "brand", "brands", "category", "categories", "unit", "units", "item", "items", "price history")) {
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

    public enum BusinessIntent {
        MASTER_SEARCH,
        COUNT,
        SUMMARY,
        RANKING,
        AGGREGATION,
        COMPARISON,
        TREND_ANALYSIS,
        BALANCE_ANALYSIS,
        LEDGER_LOOKUP,
        DETAIL_LOOKUP,
        FILTERED_SEARCH,
        CROSS_MODULE_ANALYSIS,
        DOCUMENT_KNOWLEDGE,
        FOLLOW_UP,
        GENERAL_QUESTION,
        CLARIFICATION_REQUIRED
    }

    public record UnderstandingResult(
            IntentType intent,
            BusinessIntent businessIntent,
            String domain,
            String metric,
            String rankingDirection,
            boolean followUp,
            boolean comparisonRequested,
            String explicitIdentifier
    ) {
    }
}
