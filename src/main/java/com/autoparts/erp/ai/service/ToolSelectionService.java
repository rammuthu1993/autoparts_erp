package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.tools.BusinessTools;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Selects one or more validated ERP tools for a business question or follow-up.
 * Handles all ERP domains (sales, purchases, invoices, products, stock, ledger,
 * expenses, customers, suppliers, brands, categories, cash register, tax, reports).
 */
@Service
public class ToolSelectionService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern LIMIT_PATTERN = Pattern.compile("(?i)\\b(?:top|limit(?:\\s+to)?|only|first|last|show)\\s+(\\d{1,3})\\b");

    public List<BusinessTools.ToolInvocation> selectTools(
            String question,
            QuestionUnderstandingService.UnderstandingResult understanding,
            ConversationService.ConversationState state
    ) {
        String lower = question == null ? "" : question.toLowerCase(Locale.ROOT).trim();
        LocalDate[] range = extractDateRange(lower);
        Integer explicitLimit = extractLimit(lower);

        // 1. Contextual follow-up: reuse or refine prior operation/entity
        if (understanding.followUp() && state != null && state.lastToolName() != null) {
            String toolName = refineFollowUpTool(lower, state);
            LocalDate from = range[0] != null ? range[0] : state.lastDateFrom();
            LocalDate to = range[1] != null ? range[1] : state.lastDateTo();
            int limit = explicitLimit != null ? explicitLimit : state.lastLimit();
            String term = !state.lastEntityToken().isBlank() ? state.lastEntityToken() : state.lastSearchTerm();
            return List.of(new BusinessTools.ToolInvocation(toolName, term, from, to, "", limit));
        }

        // 2. Multi-tool detection for combined cross-domain questions
        List<BusinessTools.ToolInvocation> multi = detectMultiTool(lower, range, explicitLimit != null ? explicitLimit : 20);
        if (!multi.isEmpty()) {
            return multi;
        }

        // 3. Single-tool selection across all ERP domains
        String toolName = selectSingleTool(lower, understanding.explicitIdentifier());
        String term = resolveSearchTerm(question, toolName, understanding.explicitIdentifier());
        int limit = resolveLimit(lower, toolName, explicitLimit);

        return List.of(new BusinessTools.ToolInvocation(toolName, term, range[0], range[1], "", limit));
    }

    private static String refineFollowUpTool(String lower, ConversationService.ConversationState state) {
        if (containsAny(lower, "stock", "quantity", "available") && !state.lastEntityToken().isBlank()) {
            return "STOCK_LOOKUP";
        }
        if (containsAny(lower, "ledger", "statement") && "CUSTOMER".equals(state.lastDomain())) {
            return "CUSTOMER_LEDGER";
        }
        if (containsAny(lower, "ledger", "statement") && "SUPPLIER".equals(state.lastDomain())) {
            return "SUPPLIER_LEDGER";
        }
        if (containsAny(lower, "payment") && "PURCHASE".equals(state.lastDomain())) {
            return "PURCHASE_PAYMENT_SUMMARY";
        }
        if (containsAny(lower, "payment") && "SALES".equals(state.lastDomain())) {
            return "SALES_PAYMENT_BREAKDOWN";
        }
        return state.lastToolName();
    }

    private static List<BusinessTools.ToolInvocation> detectMultiTool(String lower, LocalDate[] range, int limit) {
        if (!lower.contains(" and ") && !lower.contains(" vs ") && !lower.contains(",")) {
            return List.of();
        }
        List<BusinessTools.ToolInvocation> list = new ArrayList<>();
        if (containsAny(lower, "sales", "revenue") && containsAny(lower, "expense", "expenses")) {
            list.add(new BusinessTools.ToolInvocation("SALES_SUMMARY", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("EXPENSE_SUMMARY", "", range[0], range[1], "", limit));
        } else if (containsAny(lower, "sales", "revenue") && containsAny(lower, "purchase", "purchases")) {
            list.add(new BusinessTools.ToolInvocation("SALES_SUMMARY", "", range[0], range[1], "", limit));
            list.add(new BusinessTools.ToolInvocation("PURCHASE_SUMMARY", "", range[0], range[1], "", limit));
        } else if (containsAny(lower, "brand", "brands") && containsAny(lower, "categor")) {
            list.add(new BusinessTools.ToolInvocation("BRAND_LIST", "", null, null, "", limit));
            list.add(new BusinessTools.ToolInvocation("CATEGORY_LIST", "", null, null, "", limit));
        }
        return list;
    }

    private static String selectSingleTool(String q, String explicitIdentifier) {
        // Stock & Inventory
        if (containsAny(q, "current stock", "stock of", "available stock", "quantity of", "how much stock", "stock for")
                && !explicitIdentifier.isEmpty()) return "STOCK_LOOKUP";
        if (containsAny(q, "low stock", "low on stock", "running low", "out of stock", "reorder", "below minimum")) return "LOW_STOCK";
        if (containsAny(q, "stock value", "inventory valuation", "inventory value")) return "STOCK_VALUATION";
        if (containsAny(q, "inventory movement", "stock movement", "stock history", "movement history")) return "INVENTORY_MOVEMENTS";

        // Ledgers
        if (containsAny(q, "customer ledger", "customer statement", "customer account statement")) return "CUSTOMER_LEDGER";
        if (containsAny(q, "supplier ledger", "supplier statement", "supplier account statement")) return "SUPPLIER_LEDGER";
        if (containsAny(q, "sales ledger", "sales book")) return "SALES_LEDGER";
        if (containsAny(q, "purchase ledger", "purchase book")) return "PURCHASE_LEDGER";

        // Categories & Brands
        if (containsAny(q, "expense categor", "expense head")) return "EXPENSE_CATEGORY_LIST";
        if (containsAny(q, "category", "categories")) return "CATEGORY_LIST";
        if (containsAny(q, "brand", "brands")) return "BRAND_LIST";

        // Admin & Settings & Reports
        if (containsAny(q, "permission", "permissions")) return "PERMISSION_LIST";
        if (containsAny(q, "role", "roles")) return "ROLE_LIST";
        if (containsAny(q, "settings", "business profile", "invoice settings", "financial year")) return "SETTINGS_SUMMARY";
        if (containsAny(q, "analytics", "report", "dashboard", "kpi", "overview")) return "REPORTS_OVERVIEW";
        if (containsAny(q, "gst", "tax rate", "tax setup", "tax configuration")) return "TAX_RATE_LIST";
        if (containsAny(q, "audit", "activity log")) return "AUDIT_SEARCH";

        // Cash Register & Daily Closing
        if (containsAny(q, "cash session", "open register", "cash register status")) return "CASH_SESSION_STATUS";
        if (containsAny(q, "cash register", "cash difference", "cash variance")) return "CASH_SESSION_SUMMARY";
        if (containsAny(q, "daily closing", "day closing", "end of day")) return "DAILY_CLOSING_SUMMARY";

        // Sales & Invoices
        if (containsAny(q, "top selling", "best selling", "most sold")) return "SALES_TOP_PRODUCTS";
        if (containsAny(q, "sales cancellation", "cancelled invoice", "canceled invoice")) return "SALES_CANCELLATION_SUMMARY";
        if (containsAny(q, "sales refund", "refunds", "refund")) return "SALES_REFUND_SUMMARY";
        if (containsAny(q, "sales return", "customer return")) return "SALES_RETURN_SUMMARY";
        if (containsAny(q, "sales payment", "payment method", "collection breakdown")) return "SALES_PAYMENT_BREAKDOWN";
        if (containsAny(q, "recent sales", "latest sales", "sales invoice", "invoices", "invoice")
                || explicitIdentifier.toUpperCase(Locale.ROOT).startsWith("INV")) return "SALES_INVOICE_SEARCH";
        if (containsAny(q, "sales", "revenue", "turnover")) return "SALES_SUMMARY";

        // Purchases
        if (containsAny(q, "purchase return", "returned to supplier")) return "PURCHASE_RETURN_SUMMARY";
        if (containsAny(q, "purchase payment", "supplier payment")) return "PURCHASE_PAYMENT_SUMMARY";
        if (containsAny(q, "recent purchase", "latest purchase", "purchase order", "purchase orders",
                "purchase number", "purchase no", "purchase invoice", "purchase details")
                || explicitIdentifier.toUpperCase(Locale.ROOT).startsWith("PUR")) return "PURCHASE_SEARCH";
        if (containsAny(q, "purchase", "purchases", "procurement")) return "PURCHASE_SUMMARY";

        // Expenses
        if (containsAny(q, "expense", "expenses")) return "EXPENSE_SUMMARY";

        // Customers & Suppliers
        if (containsAny(q, "customer balance", "outstanding customer", "outstanding balance", "receivable", "customer due")) return "CUSTOMER_BALANCES";
        if (containsAny(q, "customer count", "customers count", "how many customers", "total customers", "total customer",
                "number of customers", "count of customers", "count customers", "no of customers")) return "CUSTOMER_COUNT";
        if (containsAny(q, "customer", "customers")) return "CUSTOMER_SEARCH";

        if (containsAny(q, "supplier credit", "supplier credits")) return "SUPPLIER_CREDIT_SUMMARY";
        if (containsAny(q, "supplier count", "suppliers count", "how many suppliers", "total suppliers", "total supplier",
                "number of suppliers", "count of suppliers", "count suppliers", "no of suppliers")) return "SUPPLIER_COUNT";
        if (containsAny(q, "supplier", "suppliers")) return "SUPPLIER_SEARCH";

        // Products
        if (containsAny(q, "product count", "products count", "how many products", "total products", "total product",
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
        if (toolName.endsWith("_COUNT") || toolName.endsWith("_SUMMARY") || "LATEST_PRODUCT".equals(toolName)) {
            return "";
        }
        return question.replaceAll(
                        "(?i)\\b(show|find|search|list|give me|what is|what are|how many|please|get|fetch|display|view|check|tell|me|us|all|recent|latest|last|first|total|count|number|no|found|available|active|existing|are|there|any|products?|customers?|suppliers?|sales|purchases?|orders?|expenses?|returns?|stock|inventory|low|out of|items?|parts?|partnumber|part_no|sku|code|details|category|categories|brand|brands|invoices?|audit|logs?|roles?|permissions?|for|the|of|in)\\b",
                        " ")
                .replace("?", " ")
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
        Matcher m = LIMIT_PATTERN.matcher(q);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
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
