package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.tools.BusinessTools;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dynamically selects one or more validated ERP tools using structured
 * {@link QuestionUnderstandingService.UnderstandingResult} (intent, domain, metric,
 * ranking, comparison, and follow-up state).
 */
@Service
public class ToolSelectionService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern LIMIT_DIGIT_PATTERN = Pattern.compile(
            "(?i)\\b(?:top|limit(?:\\s+to)?|only|first|last|show)\\s+(?:the\\s+)?(\\d{1,3})\\b"
    );
    private static final Pattern LIMIT_WORD_PATTERN = Pattern.compile(
            "(?i)\\b(?:top|only|first|last|show)\\s+(?:the\\s+)?(one|two|three|four|five|six|seven|eight|nine|ten|fifteen|twenty)\\b"
    );
    private static final Map<String, Integer> NUMBER_WORDS = Map.ofEntries(
            Map.entry("one", 1), Map.entry("two", 2), Map.entry("three", 3),
            Map.entry("four", 4), Map.entry("five", 5), Map.entry("six", 6),
            Map.entry("seven", 7), Map.entry("eight", 8), Map.entry("nine", 9),
            Map.entry("ten", 10), Map.entry("fifteen", 15), Map.entry("twenty", 20)
    );

    public List<BusinessTools.ToolInvocation> selectTools(
            String question,
            QuestionUnderstandingService.UnderstandingResult understanding,
            ConversationService.ConversationState state
    ) {
        String lower = question == null ? "" : question.toLowerCase(Locale.ROOT).trim();
        LocalDate[] range = extractDateRange(lower);
        Integer explicitLimit = extractLimit(lower);

        // 1. Contextual follow-up (including period comparisons like "Compare with yesterday")
        if (understanding.followUp() && state != null && state.lastToolName() != null) {
            if (understanding.comparisonRequested()) {
                LocalDate[] currentRange = state.lastDateFrom() != null
                        ? new LocalDate[]{state.lastDateFrom(), state.lastDateTo()}
                        : new LocalDate[]{LocalDate.now(BUSINESS_ZONE), LocalDate.now(BUSINESS_ZONE)};
                LocalDate[] compareRange = range[0] != null ? range : previousPeriodOf(currentRange);
                return List.of(
                        new BusinessTools.ToolInvocation(state.lastToolName(), state.lastSearchTerm(), currentRange[0], currentRange[1], "", state.lastLimit()),
                        new BusinessTools.ToolInvocation(state.lastToolName(), state.lastSearchTerm(), compareRange[0], compareRange[1], "", state.lastLimit())
                );
            }

            String toolName = refineFollowUpTool(lower, state);
            LocalDate from = range[0] != null ? range[0] : state.lastDateFrom();
            LocalDate to = range[1] != null ? range[1] : state.lastDateTo();
            int limit = explicitLimit != null ? explicitLimit : state.lastLimit();
            String term = resolveFollowUpTerm(toolName, state);
            return List.of(new BusinessTools.ToolInvocation(toolName, term, from, to, "", limit));
        }

        // 2. Multi-tool detection for combined cross-domain questions
        List<BusinessTools.ToolInvocation> multi = detectMultiTool(lower, range, explicitLimit != null ? explicitLimit : 20);
        if (!multi.isEmpty()) {
            return multi;
        }

        // 3. Intent + Domain + Metric driven single-tool selection
        String toolName = selectSingleTool(lower, understanding);
        String term = resolveSearchTerm(question, toolName, understanding.explicitIdentifier());
        int limit = resolveLimit(lower, toolName, explicitLimit);

        return List.of(new BusinessTools.ToolInvocation(toolName, term, range[0], range[1], "", limit));
    }

    private static String resolveFollowUpTerm(String targetTool, ConversationService.ConversationState state) {
        if ("LOW_STOCK".equals(targetTool) || "SALES_TOP_PRODUCTS".equals(targetTool)) {
            return "";
        }
        if ("CUSTOMER_BALANCES".equals(targetTool) && "CUSTOMER_TOP".equals(state.lastToolName())) {
            return "";
        }
        return !state.lastEntityToken().isBlank() ? state.lastEntityToken() : state.lastSearchTerm();
    }

    private static String refineFollowUpTool(String lower, ConversationService.ConversationState state) {
        if (containsAny(lower, "sell the most", "sells the most", "selling more")) {
            return "SALES_TOP_PRODUCTS";
        }
        if (containsAny(lower, "price history")) {
            return "PRODUCT_PRICE_HISTORY";
        }
        if (containsAny(lower, "stock", "quantity", "available")) {
            return "SALES_TOP_PRODUCTS".equals(state.lastToolName()) || state.lastEntityToken().isBlank()
                    ? "LOW_STOCK"
                    : "STOCK_LOOKUP";
        }
        if (containsAny(lower, "products were sold", "products in that invoice")) {
            return "SALES_INVOICE_ITEMS";
        }
        if (containsAny(lower, "products were purchased")) {
            return "PURCHASE_ITEMS";
        }
        if (containsAny(lower, "use this rate", "tax mapping")) {
            return "PRODUCT_TAX_MAPPINGS";
        }
        if (containsAny(lower, "which category", "highest spending") && "EXPENSE".equals(state.lastDomain())) {
            return "EXPENSE_BY_CATEGORY";
        }
        if (containsAny(lower, "movement", "cash in", "cash out") && "CASH".equals(state.lastDomain())) {
            return "CASH_MOVEMENTS";
        }
        if (containsAny(lower, "cash difference") && "CASH".equals(state.lastDomain())) {
            return "CASH_SESSION_SUMMARY";
        }
        if (containsAny(lower, "ledger", "statement") && "CUSTOMER".equals(state.lastDomain())) {
            return "CUSTOMER_LEDGER";
        }
        if (containsAny(lower, "ledger", "statement") && "SUPPLIER".equals(state.lastDomain())) {
            return "SUPPLIER_LEDGER";
        }
        if (containsAny(lower, "outstanding", "balance", "owe")) {
            return "SUPPLIER".equals(state.lastDomain()) ? "SUPPLIER_BALANCES" : "CUSTOMER_BALANCES";
        }
        if (containsAny(lower, "payment") && "PURCHASE".equals(state.lastDomain())) {
            return "PURCHASE_PAYMENT_SUMMARY";
        }
        if (containsAny(lower, "payment") && "SALES".equals(state.lastDomain())) {
            return "SALES_PAYMENT_BREAKDOWN";
        }
        if (containsAny(lower, "credit") && "SUPPLIER".equals(state.lastDomain())) {
            return "SUPPLIER_CREDIT_SUMMARY";
        }
        return state.lastToolName();
    }

    private static List<BusinessTools.ToolInvocation> detectMultiTool(String lower, LocalDate[] range, int limit) {
        if (containsAny(lower, "overall business health", "business health summary")) {
            return List.of(
                    new BusinessTools.ToolInvocation("REPORTS_OVERVIEW", "", range[0], range[1], "", limit),
                    new BusinessTools.ToolInvocation("SALES_SUMMARY", "", range[0], range[1], "", limit),
                    new BusinessTools.ToolInvocation("PURCHASE_SUMMARY", "", range[0], range[1], "", limit),
                    new BusinessTools.ToolInvocation("EXPENSE_SUMMARY", "", range[0], range[1], "", limit)
            );
        }
        if (!lower.contains(" and ") && !lower.contains(" vs ") && !lower.contains(",")
                && !lower.contains(" with ") && !lower.contains(" but ")) {
            return List.of();
        }
        List<BusinessTools.ToolInvocation> list = new ArrayList<>();
        if (containsAny(lower, "top-selling", "top selling", "selling well", "high sales") && containsAny(lower, "stock", "low stock")) {
            list.add(new BusinessTools.ToolInvocation("SALES_TOP_PRODUCTS", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("LOW_STOCK", "", null, null, "", limit));
        } else if (containsAny(lower, "sales", "revenue") && containsAny(lower, "purchase", "purchases") && containsAny(lower, "expense", "expenses")) {
            list.add(new BusinessTools.ToolInvocation("SALES_SUMMARY", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("PURCHASE_SUMMARY", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("EXPENSE_SUMMARY", "", range[0], range[1], "", limit));
        } else if (containsAny(lower, "sales", "revenue") && containsAny(lower, "return", "returns", "refund")) {
            list.add(new BusinessTools.ToolInvocation("SALES_SUMMARY", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("SALES_RETURN_SUMMARY", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("SALES_REFUND_SUMMARY", "", range[0], range[1], "", limit));
        } else if (containsAny(lower, "sales", "revenue") && containsAny(lower, "expense", "expenses")) {
            list.add(new BusinessTools.ToolInvocation("SALES_SUMMARY", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("EXPENSE_SUMMARY", "", range[0], range[1], "", limit));
        } else if (containsAny(lower, "sales", "revenue") && containsAny(lower, "purchase", "purchases")) {
            list.add(new BusinessTools.ToolInvocation("SALES_SUMMARY", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("PURCHASE_SUMMARY", "", range[0], range[1], "", limit));
        } else if (containsAny(lower, "sales", "revenue") && containsAny(lower, "daily closing", "cash closing")) {
            list.add(new BusinessTools.ToolInvocation("SALES_SUMMARY", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("DAILY_CLOSING_SUMMARY", "", range[0], range[1], "", limit));
        } else if (containsAny(lower, "inventory valuation", "stock value") && containsAny(lower, "purchase", "purchases")) {
            list.add(new BusinessTools.ToolInvocation("STOCK_VALUATION", "", null, null, "", limit));
            list.add(new BusinessTools.ToolInvocation("PURCHASE_SUMMARY", "", range[0], range[1], "", limit));
        } else if (containsAny(lower, "customer", "customers") && containsAny(lower, "outstanding", "balance")) {
            list.add(new BusinessTools.ToolInvocation("CUSTOMER_TOP", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("CUSTOMER_BALANCES", "", range[0], range[1], "", limit));
        } else if (containsAny(lower, "brand", "brands") && containsAny(lower, "categor")) {
            list.add(new BusinessTools.ToolInvocation("BRAND_LIST", "", null, null, "", limit));
            list.add(new BusinessTools.ToolInvocation("CATEGORY_LIST", "", null, null, "", limit));
        }
        return list;
    }

    private static String selectSingleTool(String q, QuestionUnderstandingService.UnderstandingResult understanding) {
        String explicitIdentifier = understanding.explicitIdentifier();
        var intent = understanding.businessIntent();

        // 1. Specific operational lookups & analytical rankings
        if (containsAny(q, "price history")) return "PRODUCT_PRICE_HISTORY";
        if (containsAny(q, "tax mapping", "mapped to", "tax mappings", "hsn")) return "PRODUCT_TAX_MAPPINGS";
        if (containsAny(q, "unit", "units", "measurement") && !containsAny(q, "purchased the most", "sold")) return "UNIT_LIST";

        // Customer intent routing (distinguish ranking vs balance vs count vs ledger vs search)
        if ("CUSTOMER".equals(understanding.domain())) {
            if (intent == QuestionUnderstandingService.BusinessIntent.BALANCE_ANALYSIS
                    || containsAny(q, "outstanding", "balance", "owe", "receivable", "unpaid")) {
                return "CUSTOMER_BALANCES";
            }
            if (intent == QuestionUnderstandingService.BusinessIntent.COUNT) {
                return "CUSTOMER_COUNT";
            }
            if (intent == QuestionUnderstandingService.BusinessIntent.RANKING
                    || containsAny(q, "buy more", "buys more", "buys the most", "bought the most",
                    "biggest customer", "best customer", "top customer", "highest-value customer",
                    "most frequent customer", "generated the highest revenue")) {
                return "QUANTITY".equals(understanding.metric()) ? "CUSTOMER_TOP_BY_UNITS" : "CUSTOMER_TOP";
            }
            return "CUSTOMER_SEARCH";
        }

        // Supplier intent routing (distinguish ranking vs balance vs credit vs count vs search)
        if ("SUPPLIER".equals(understanding.domain())) {
            if (containsAny(q, "supplier credit", "supplier credits")) return "SUPPLIER_CREDIT_SUMMARY";
            if (intent == QuestionUnderstandingService.BusinessIntent.BALANCE_ANALYSIS
                    || containsAny(q, "outstanding", "balance", "owe")) {
                return "SUPPLIER_BALANCES";
            }
            if (intent == QuestionUnderstandingService.BusinessIntent.COUNT) {
                return "SUPPLIER_COUNT";
            }
            if (intent == QuestionUnderstandingService.BusinessIntent.RANKING
                    || containsAny(q, "highest purchase", "top supplier", "purchase from the most", "most from")) {
                return "SUPPLIER_TOP";
            }
            return "SUPPLIER_SEARCH";
        }

        // Generic balance check even when "customer"/"supplier" word is omitted
        if (containsAny(q, "customer balance", "outstanding customer", "outstanding balance", "receivable", "customer due", "owe us")) {
            return "CUSTOMER_BALANCES";
        }

        // Ledgers
        if (containsAny(q, "customer ledger", "customer statement", "customer account statement")) return "CUSTOMER_LEDGER";
        if (containsAny(q, "supplier ledger", "supplier statement", "supplier account statement")) return "SUPPLIER_LEDGER";
        if (containsAny(q, "sales ledger", "sales book")) return "SALES_LEDGER";
        if (containsAny(q, "purchase ledger", "purchase book")) return "PURCHASE_LEDGER";
        if (containsAny(q, "ledger", "statement")) return "CUSTOMER_LEDGER";

        // Stock & Inventory
        if (containsAny(q, "current stock", "stock of", "available stock", "quantity of", "how much stock", "stock for")
                && !explicitIdentifier.isEmpty()) return "STOCK_LOOKUP";
        if (containsAny(q, "low stock", "low on stock", "running low", "out of stock", "reorder", "below minimum", "stockout")) return "LOW_STOCK";
        if (containsAny(q, "categor") && containsAny(q, "inventory valuation", "stock value", "inventory value")) return "CATEGORY_INVENTORY_VALUE";
        if (containsAny(q, "stock value", "inventory valuation", "inventory value")) return "STOCK_VALUATION";
        if (containsAny(q, "inventory movement", "stock movement", "stock history", "movement history")) return "INVENTORY_MOVEMENTS";
        if (containsAny(q, "no sales", "slow-moving", "slow moving")) return "PRODUCT_NO_SALES";

        // Categories & Brands
        if (containsAny(q, "expenses by category", "expense by category", "highest spending", "category spending")) return "EXPENSE_BY_CATEGORY";
        if (containsAny(q, "expense categor", "expense head")) return "EXPENSE_CATEGORY_LIST";
        if (containsAny(q, "category", "categories")) return "CATEGORY_LIST";
        if (containsAny(q, "brand", "brands")) return "BRAND_LIST";

        // Admin & Settings & Reports
        if (containsAny(q, "which users", "list users", "all users", "active users", "locked users", "users assigned")) return "USER_LIST";
        if (containsAny(q, "permission", "permissions")) return "PERMISSION_LIST";
        if (containsAny(q, "role", "roles")) return "ROLE_LIST";
        if (containsAny(q, "settings", "business profile", "invoice settings", "financial year")) return "SETTINGS_SUMMARY";
        if (containsAny(q, "analytics", "report", "dashboard", "kpi", "overview")) return "REPORTS_OVERVIEW";
        if (containsAny(q, "gst", "tax rate", "tax setup", "tax configuration")) return "TAX_RATE_LIST";
        if (containsAny(q, "audit", "activity log")) return "AUDIT_SEARCH";

        // Cash Register & Daily Closing
        if (containsAny(q, "cash movement", "cash register movement", "session movement", "cash in", "cash out")) return "CASH_MOVEMENTS";
        if (containsAny(q, "cash session", "open register", "cash register status")) return "CASH_SESSION_STATUS";
        if (containsAny(q, "cash register", "cash difference", "cash variance")) return "CASH_SESSION_SUMMARY";
        if (containsAny(q, "daily closing", "day closing", "end of day")) return "DAILY_CLOSING_SUMMARY";

        // Sales & Invoices
        if (containsAny(q, "which month", "monthly sales", "highest sales", "sales trend")) return "SALES_MONTHLY_TREND";
        if (containsAny(q, "highest revenue", "most revenue") && containsAny(q, "product", "products")) return "PRODUCT_TOP_REVENUE";
        if (containsAny(q, "products in that invoice", "products were sold", "invoice items")) return "SALES_INVOICE_ITEMS";
        if (containsAny(q, "top selling", "best selling", "most sold", "sell the most", "sells the most", "selling more",
                "top-performing products", "top five selling", "top ten selling")) return "SALES_TOP_PRODUCTS";
        if (containsAny(q, "sales cancellation", "cancelled invoice", "canceled invoice", "cancelled sales")) return "SALES_CANCELLATION_SUMMARY";
        if (containsAny(q, "sales refund", "refunds", "refund", "refunded")) return "SALES_REFUND_SUMMARY";
        if (containsAny(q, "sales return", "customer return")) return "SALES_RETURN_SUMMARY";
        if (containsAny(q, "sales payment", "payment method", "collection breakdown", "cash sales", "upi sales", "card sales")) return "SALES_PAYMENT_BREAKDOWN";
        if (containsAny(q, "recent sales", "latest sales", "sales invoice", "invoices", "invoice", "unpaid")
                || explicitIdentifier.toUpperCase(Locale.ROOT).startsWith("INV")) return "SALES_INVOICE_SEARCH";
        if (containsAny(q, "sales", "revenue", "turnover")) return "SALES_SUMMARY";

        // Purchases
        if (containsAny(q, "highest purchase quantity", "most purchased products")) return "PURCHASE_TOP_PRODUCTS";
        if (containsAny(q, "products were purchased", "purchase items")) return "PURCHASE_ITEMS";
        if (containsAny(q, "purchase return", "returned to supplier")) return "PURCHASE_RETURN_SUMMARY";
        if (containsAny(q, "purchase payment", "supplier payment")) return "PURCHASE_PAYMENT_SUMMARY";
        if (containsAny(q, "recent purchase", "latest purchase", "purchase order", "purchase orders",
                "purchase number", "purchase no", "purchase invoice", "purchase details")
                || explicitIdentifier.toUpperCase(Locale.ROOT).startsWith("PUR")) return "PURCHASE_SEARCH";
        if (containsAny(q, "purchase", "purchases", "procurement")) return "PURCHASE_SUMMARY";

        // Expenses
        if (containsAny(q, "latest expenses", "recent expenses", "cancelled expenses", "expense details")) return "EXPENSE_DETAILS";
        if (containsAny(q, "expense", "expenses")) return "EXPENSE_SUMMARY";

        // Products
        if (intent == QuestionUnderstandingService.BusinessIntent.COUNT
                || containsAny(q, "product count", "products count", "how many products", "total products", "total product",
                "number of products", "count of products", "count products", "no of products", "how many items", "total items")) {
            return "PRODUCT_COUNT";
        }
        if (containsAny(q, "last product", "latest product", "newest product", "recent product", "recently added product")) {
            return "LATEST_PRODUCT";
        }
        if (containsAny(q, "product", "products", "part number", "partnumber", "part no", "sku", "item", "items")) {
            return "PRODUCT_SEARCH";
        }
        return "REPORTS_OVERVIEW";
    }

    private static String resolveSearchTerm(String question, String toolName, String explicitIdentifier) {
        if (!explicitIdentifier.isEmpty()) {
            return explicitIdentifier;
        }
        if (question == null) {
            return "";
        }
        if (toolName.endsWith("_COUNT") || toolName.endsWith("_SUMMARY") || toolName.endsWith("_TOP")
                || toolName.endsWith("_TOP_BY_UNITS") || toolName.endsWith("_TREND")
                || "LATEST_PRODUCT".equals(toolName) || "LOW_STOCK".equals(toolName) || "STOCK_VALUATION".equals(toolName)) {
            return "";
        }
        return question.replaceAll(
                        "(?i)\\b(which|who|whom|whose|what|when|where|why|how|have|has|had|do|does|did|can|could|should|would|will|are|is|was|were|be|been|being|with|without|still|not|no|only|most|highest|lowest|best|worst|top|much|many|more|less|outstanding|balance|balances|receivable|due|pending|unpaid|paid|completed|draft|cancelled|canceled|received|locked|active|inactive|their|our|my|your|his|her|its|this|that|these|those|them|they|we|you|i|it|by|to|from|on|at|into|about|between|and|or|but|if|as|an|a|the|of|in|for|today|yesterday|week|month|year|days?|last|first|previous|next|current|same|based|using|per|each|every|any|some|all|recent|latest|total|count|number|found|available|existing|there|value|amount|price|cost|selling|summary|status|method|breakdown|report|overview|list|search|find|show|give|me|us|tell|get|fetch|display|view|check|please|explain|compare|summarize|difference|discrepancy|discrepancies|movements?|sessions?|closings?|registers?|tax|gst|rates?|setup|configuration|configured|settings|profile|ledgers?|statements?|credits?|refunds?|refunded|cancellations?|returns?|returned|spending|categor(?:y|ies)|brands?|units?|users?|roles?|permissions?|audit|logs?|history|mappings?|mapped|hsn|products?|customers?|suppliers?|vendors?|sales?|purchases?|orders?|invoices?|expenses?|stock|inventory|low|out|items?|parts?|partnumber|part_no|sku|code|name|phone|email|address|details)\\b",
                        " ")
                .replaceAll("[?.!,;:]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static int resolveLimit(String lower, String toolName, Integer explicitLimit) {
        if (explicitLimit != null) {
            return Math.max(1, Math.min(explicitLimit, 100));
        }
        if ("LATEST_PRODUCT".equals(toolName) && (lower.contains("last product") || lower.contains("latest product"))) {
            return 1;
        }
        return 20;
    }

    private static Integer extractLimit(String q) {
        Matcher digitMatcher = LIMIT_DIGIT_PATTERN.matcher(q);
        if (digitMatcher.find()) {
            try {
                return Integer.parseInt(digitMatcher.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        Matcher wordMatcher = LIMIT_WORD_PATTERN.matcher(q);
        if (wordMatcher.find()) {
            return NUMBER_WORDS.get(wordMatcher.group(1).toLowerCase(Locale.ROOT));
        }
        return null;
    }

    private static LocalDate[] previousPeriodOf(LocalDate[] range) {
        if (range == null || range[0] == null) {
            LocalDate yesterday = LocalDate.now(BUSINESS_ZONE).minusDays(1);
            return new LocalDate[]{yesterday, yesterday};
        }
        LocalDate from = range[0];
        LocalDate to = range[1] != null ? range[1] : from;
        long days = java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1;
        LocalDate prevTo = from.minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(days - 1);
        return new LocalDate[]{prevFrom, prevTo};
    }

    private static LocalDate[] extractDateRange(String q) {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        if (q.contains("today")) return new LocalDate[]{today, today};
        if (q.contains("yesterday")) {
            LocalDate y = today.minusDays(1);
            return new LocalDate[]{y, y};
        }
        if (q.contains("this week")) {
            return new LocalDate[]{today.minusDays(today.getDayOfWeek().getValue() - 1L), today};
        }
        if (q.contains("last week")) {
            LocalDate start = today.minusDays(today.getDayOfWeek().getValue() - 1L);
            return new LocalDate[]{start.minusWeeks(1), start.minusDays(1)};
        }
        if (q.contains("this month")) return new LocalDate[]{today.withDayOfMonth(1), today};
        if (q.contains("last month")) {
            LocalDate first = today.minusMonths(1).withDayOfMonth(1);
            return new LocalDate[]{first, first.withDayOfMonth(first.lengthOfMonth())};
        }
        if (q.contains("this year")) return new LocalDate[]{today.withDayOfYear(1), today};
        if (q.contains("last year")) {
            int prevYear = today.getYear() - 1;
            return new LocalDate[]{LocalDate.of(prevYear, 1, 1), LocalDate.of(prevYear, 12, 31)};
        }
        for (Month m : Month.values()) {
            if (q.contains(m.name().toLowerCase(Locale.ROOT))) {
                int year = m.getValue() > today.getMonthValue() ? today.getYear() - 1 : today.getYear();
                LocalDate first = LocalDate.of(year, m, 1);
                return new LocalDate[]{first, first.withDayOfMonth(first.lengthOfMonth())};
            }
        }
        return new LocalDate[]{null, null};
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
