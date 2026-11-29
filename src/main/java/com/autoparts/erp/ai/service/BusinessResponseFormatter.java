package com.autoparts.erp.ai.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.autoparts.erp.ai.model.AiIntentPlan;
import com.autoparts.erp.ai.model.AiOperation;
import com.autoparts.erp.ai.model.AiOperationResult;

/**
 * Deterministic rendering of verified ERP tool results.
 * The LLM is never asked to invent or recalculate database values.
 */
@Component
public class BusinessResponseFormatter {

    public String format(AiIntentPlan plan, AiOperationResult result) {
        if (plan == null || result == null) {
            return "I could not complete the business query. Please try again.";
        }
        if (result.accessDenied()) {
            return "You do not have permission to view this business information.";
        }
        if (!result.success()) {
            return StringUtils.hasText(result.errorMessage())
                    ? "I could not retrieve the requested ERP information: " + result.errorMessage()
                    : "I could not retrieve the requested ERP information.";
        }

        Object data = result.data();
        AiOperation operation = plan.operation();

        if (operation == AiOperation.SUPPLIER_COUNT) {
            return "Supplier summary\n\nTotal suppliers: " + data;
        }
        if (operation == AiOperation.CUSTOMER_COUNT) {
            return "Customer summary\n\nTotal customers: " + data;
        }
        if (operation == AiOperation.PRODUCT_COUNT) {
            return "Product summary\n\nTotal active products: " + data;
        }
        if (data == null || (data instanceof List<?> list && list.isEmpty())
                || (data instanceof Map<?, ?> map && map.isEmpty())) {
            return emptyMessage(operation);
        }
        if (data instanceof List<?> rows) {
            return appendPeriod(plan, formatRows(operation, rows));
        }
        if (data instanceof Map<?, ?> map) {
            return appendPeriod(plan, formatMap(operation, map));
        }
        return "Result: " + data;
    }

    private String appendPeriod(AiIntentPlan plan, String response) {
        if (StringUtils.hasText(plan.startDate()) && StringUtils.hasText(plan.endDate())) {
            return response + "\\n\\nReporting period: " + plan.startDate() + " to " + plan.endDate();
        }
        return response;
    }

    private String emptyMessage(AiOperation operation) {
        return switch (operation) {
            case PRODUCT_STOCK, PRODUCT_DETAILS -> "I couldn't find a product matching that identifier. Please check the product code or part number.";
            case SUPPLIER_SEARCH, SUPPLIER_DETAILS -> "No matching supplier records were found.";
            case CUSTOMER_SEARCH, CUSTOMER_DETAILS -> "No matching customer records were found.";
            case SALES_SEARCH, SALES_LOOKUP, SALE_DETAILS -> "No matching sales invoices were found.";
            case PURCHASE_SEARCH, PURCHASE_LOOKUP, PURCHASE_DETAILS -> "No matching purchase records were found.";
            default -> "No records were found for the requested criteria.";
        };
    }

    private String formatRows(AiOperation operation, List<?> rows) {
        StringBuilder out = new StringBuilder();
        out.append(title(operation)).append("\n\n");
        int index = 0;
        for (Object row : rows) {
            if (!(row instanceof Map<?, ?> map)) {
                out.append(++index).append(". ").append(row).append("\n");
                continue;
            }
            out.append(++index).append(". ");
            StringJoiner fields = new StringJoiner(" | ");
            map.forEach((key, value) -> {
                if (value != null) {
                    fields.add(humanize(String.valueOf(key)) + ": " + value);
                }
            });
            out.append(fields).append("\n");
        }
        out.append("\nRecords returned: ").append(rows.size());
        return out.toString();
    }

    private String formatMap(AiOperation operation, Map<?, ?> map) {
        StringBuilder out = new StringBuilder(title(operation)).append("\n\n");
        map.forEach((key, value) -> {
            if (value != null) {
                out.append(humanize(String.valueOf(key))).append(": ")
                   .append(value).append("\n");
            }
        });
        return out.toString().trim();
    }

    private String title(AiOperation operation) {
        return operation.name().replace('_', ' ');
    }

    private String humanize(String key) {
        String[] parts = key.replace('_', ' ').split("\\s+");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) out.append(' ');
            out.append(part.substring(0, 1).toUpperCase()).append(part.substring(1));
        }
        return out.toString();
    }
}
