package com.autoparts.erp.ai.service;

import org.springframework.stereotype.Service;

import com.autoparts.erp.ai.enums.AnswerFocus;
import com.autoparts.erp.ai.enums.BusinessIntent;
import com.autoparts.erp.ai.enums.IntentType;
import com.autoparts.erp.ai.model.ConversationState;
import com.autoparts.erp.ai.model.UnderstandingResult;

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

    public UnderstandingResult understand(String question, ConversationState state) {
        String q = question == null ? "" : question.trim();
        String lower = q.toLowerCase(Locale.ROOT);

        if (DESTRUCTIVE_VERB.matcher(lower).find()) {
            return new UnderstandingResult(
                    IntentType.UNSUPPORTED_WRITE, BusinessIntent.GENERAL_QUESTION,
                    null, null, null, false, false, "", AnswerFocus.STATUS
            );
        }

        String explicitDomain = detectDomain(lower);
        String explicitIdentifier = extractIdentifier(q);
        String anaphoraCandidate = lower.replaceAll("\\b(this|that)\\s+(month|week|year|quarter|day)\\b", " ");
        boolean hasAnaphora = ANAPHORA_PATTERN.matcher(anaphoraCandidate).find();
        boolean comparisonRequested = containsAny(lower, "compare", " vs ", "versus", "growth");

        boolean hasPrior = state != null && state.lastToolName() != null;
        boolean sameOrNoDomain = explicitDomain == null || explicitDomain.equals(state != null ? state.lastDomain() : null);
        boolean isStandaloneStockQuery = containsAny(lower, "low stock", "out of stock");
        boolean isFollowUp = hasPrior
                && explicitIdentifier.isEmpty()
                && !isStandaloneStockQuery
                && (hasAnaphora || (explicitDomain == null && isFollowUpPhrase(lower)) || (sameOrNoDomain && isFollowUpPhrase(lower)));

        if (isDocumentQuestion(lower)) {
            return new UnderstandingResult(
                    IntentType.DOCUMENT, BusinessIntent.DOCUMENT_KNOWLEDGE,
                    "DOCUMENT", null, null, isFollowUp, false, explicitIdentifier, AnswerFocus.SUMMARY
            );
        }

        String effectiveDomain = explicitDomain != null
                ? explicitDomain
                : (isFollowUp && state != null ? state.lastDomain() : null);
        String metric = detectMetric(lower, effectiveDomain);
        String rankingDirection = detectRankingDirection(lower);
        BusinessIntent businessIntent = classifyBusinessIntent(lower, effectiveDomain, metric, rankingDirection, comparisonRequested, isFollowUp, explicitIdentifier);
        AnswerFocus answerFocus = detectAnswerFocus(lower, effectiveDomain, businessIntent, comparisonRequested);

        if (effectiveDomain != null || isFollowUp || !explicitIdentifier.isEmpty() || comparisonRequested) {
            return new UnderstandingResult(
                    IntentType.BUSINESS, businessIntent, effectiveDomain,
                    metric, rankingDirection, isFollowUp, comparisonRequested, explicitIdentifier, answerFocus
            );
        }

        return new UnderstandingResult(
                IntentType.GENERAL, BusinessIntent.GENERAL_QUESTION,
                null, null, null, false, false, "", AnswerFocus.SUMMARY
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
                "policy", "policies", "sop", "manual", "guideline", "guidelines",
                "procedure", "procedures", "warranty", "return policy", "refund policy",
                "company rule", "handbook", "can the ai", "can ai", "is the ai", "is ai",
                "does the ai", "ai assistant", "allowed to", "permitted to",
                "who can approve", "approval limit", "approval workflow",
                "where should", "how should", "what should", "when should", "why should",
                "should the erp", "should the system", "should the assistant",
                "where does the erp", "how does the erp");
    }

    private static boolean isFollowUpPhrase(String lower) {
        return containsAny(lower,
                "last month", "this month", "last week", "this week", "today", "yesterday",
                "compare", "what about", "how about", "only ", "top ", "limit",
                "include ", "also show", "phone", "contact", "discount", "tax", "details",
                "price history", "received", "paid", "outstanding", "balance", "difference",
                "movements", "applied", "products were sold", "products were purchased",
                "which category", "highest spending", "current stock", "stocks available",
                "stock available", "available stock", "how much stock", "how many stock",
                "how many stocks", "in stock", "minimum stock", "min stock", "quarantine",
                "scrap", "quantity", "available", "qty",
                "use this rate", "sell the most", "sells the most", "both");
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
        if (containsAny(lower, "product", "products", "part number", "partnumber", "part no", "sku", "stock", "inventory", "brand", "brands", "category", "categories", "unit", "units", "item", "items", "price history",
                "fast moving", "fast-moving", "fast-move", "fast mover", "fast movers", "fast movement", "fast movements", "fast turnover", "stock velocity", "product movement", "product movements", "slow moving", "slow-moving", "non-moving")) {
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

    public static AnswerFocus detectAnswerFocus(
            String lower,
            String domain,
            BusinessIntent businessIntent,
            boolean comparisonRequested
    ) {
        if (containsAny(lower, "complete details", "complete product", "full details", "all details", "all fields", "everything about")) {
            return AnswerFocus.COMPLETE_DETAILS;
        }
        if ((comparisonRequested || containsAny(lower, "compare", "difference", "vs"))
                && containsAny(lower, "minimum", "min stock")
                && containsAny(lower, "available", "quantity", "qty", "stock")) {
            return AnswerFocus.STOCK_COMPARISON;
        }
        if (containsAny(lower, "quarantine")) {
            return AnswerFocus.QUARANTINE_QUANTITY;
        }
        if (containsAny(lower, "scrap")) {
            return AnswerFocus.SCRAP_QUANTITY;
        }
        if (containsAny(lower, "minimum stock", "min stock", "minimum level", "reorder level")) {
            return AnswerFocus.MINIMUM_STOCK;
        }
        if (containsAny(lower, "total quantity", "total qty", "gross stock", "total stock")) {
            return AnswerFocus.TOTAL_QUANTITY;
        }
        if (containsAny(lower, "available", "quantity", "quantities", "qty", "stocks available", "stock available", "in stock", "how much stock", "how many stock", "how many stocks")) {
            return "SALES".equals(domain) ? AnswerFocus.SALES_QUANTITY
                    : "PURCHASE".equals(domain) ? AnswerFocus.PURCHASE_QUANTITY
                    : AnswerFocus.AVAILABLE_QUANTITY;
        }
        if (containsAny(lower, "purchase price", "buying price", "cost price", "purchase rate")) {
            return AnswerFocus.PURCHASE_PRICE;
        }
        if (containsAny(lower, "selling price", "sale price", "retail price", "mrp", "selling rate")) {
            return AnswerFocus.SELLING_PRICE;
        }
        if (containsAny(lower, "product code", "item code")) {
            return AnswerFocus.PRODUCT_CODE;
        }
        if (containsAny(lower, "part number", "part no", "part_no")) {
            return AnswerFocus.PART_NUMBER;
        }
        if (containsAny(lower, "brand")) {
            return AnswerFocus.BRAND;
        }
        if (containsAny(lower, "category")) {
            return AnswerFocus.CATEGORY;
        }
        if (containsAny(lower, "contact", "phone", "mobile", "email", "address")) {
            return AnswerFocus.CONTACT_DETAILS;
        }
        if (containsAny(lower, "outstanding", "balance", "owe", "owed", "receivable", "payable", "unpaid")) {
            return AnswerFocus.OUTSTANDING_BALANCE;
        }
        if (containsAny(lower, "payment history", "payments", "payment")) {
            return AnswerFocus.PAYMENT_HISTORY;
        }
        if (containsAny(lower, "tax", "gst", "cgst", "sgst", "igst")) {
            return AnswerFocus.TAX_AMOUNT;
        }
        if (containsAny(lower, "profit", "margin")) {
            return AnswerFocus.PROFIT;
        }
        if (containsAny(lower, "low stock", "stock status", "out of stock")) {
            return AnswerFocus.STOCK_STATUS;
        }
        if (containsAny(lower, "status")) {
            return "SALES".equals(domain) ? AnswerFocus.SALES_STATUS
                    : "PURCHASE".equals(domain) ? AnswerFocus.PURCHASE_STATUS
                    : AnswerFocus.STATUS;
        }
        if (comparisonRequested) {
            return AnswerFocus.COMPARISON;
        }
        if (businessIntent == BusinessIntent.COUNT) {
            return AnswerFocus.COUNT;
        }
        if (businessIntent == BusinessIntent.SUMMARY) {
            return "SALES".equals(domain) ? AnswerFocus.TOTAL_SALES : AnswerFocus.SUMMARY;
        }
        if ("PRODUCT".equals(domain)) {
            return AnswerFocus.PRODUCT_DETAILS;
        }
        if ("CUSTOMER".equals(domain)) {
            return AnswerFocus.CUSTOMER_DETAILS;
        }
        if ("SUPPLIER".equals(domain)) {
            return AnswerFocus.SUPPLIER_DETAILS;
        }
        if ("SALES".equals(domain)) {
            return AnswerFocus.SALES_DETAILS;
        }
        if ("PURCHASE".equals(domain)) {
            return AnswerFocus.PURCHASE_DETAILS;
        }
        return AnswerFocus.ENTITY_DETAILS;
    }

    private static boolean containsAny(String value, String... terms) {
        for (String term : terms) {
            if (value.contains(term)) {
                return true;
            }
        }
        return false;
    }
}
