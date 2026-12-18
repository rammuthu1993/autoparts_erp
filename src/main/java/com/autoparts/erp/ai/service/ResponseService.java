package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.enums.AnswerFocus;
import com.autoparts.erp.ai.model.ExecutionOutcome;
import com.autoparts.erp.ai.model.OrchestratedResponse;
import com.autoparts.erp.ai.model.RagAnswer;
import com.autoparts.erp.ai.model.ToolInvocation;
import com.autoparts.erp.ai.model.ToolResult;
import com.autoparts.erp.ai.model.UnderstandingResult;
import com.autoparts.erp.ai.security.AiSecurityService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Formats verified ERP tool outcomes, RAG answers, and general LLM replies into
 * clean, user-friendly responses and applies sensitive-data output filtering.
 */
@Service
public class ResponseService {

    private static final Locale INDIA = Locale.forLanguageTag("en-IN");
    private final AiSecurityService security;

    public ResponseService(AiSecurityService security) {
        this.security = security;
    }

    public OrchestratedResponse formatFocusedBusinessOutcomes(
            String question,
            UnderstandingResult understanding,
            List<ExecutionOutcome> outcomes
    ) {
        if (outcomes == null || outcomes.isEmpty()) {
            return formatBusinessOutcomes(outcomes);
        }
        AnswerFocus focus = understanding != null && understanding.answerFocus() != null
                ? understanding.answerFocus()
                : AnswerFocus.ENTITY_DETAILS;

        if (!isSingleFieldOrComparisonFocus(focus)) {
            if (focus == AnswerFocus.COUNT && outcomes.size() == 1 && outcomes.get(0).success()
                    && outcomes.get(0).result() != null
                    && ("SALES_INVOICE_ITEMS".equals(outcomes.get(0).result().toolName())
                    || "PURCHASE_ITEMS".equals(outcomes.get(0).result().toolName()))) {
                List<Map<String, Object>> itemRows = outcomes.get(0).result().rows();
                if (!itemRows.isEmpty()) {
                    BigDecimal totalQty = BigDecimal.ZERO;
                    for (Map<String, Object> r : itemRows) {
                        BigDecimal q = toBigDecimal(r.get("quantity"));
                        if (q != null) totalQty = totalQty.add(q);
                    }
                    String ref = stringOrNull(itemRows.get(0).get("invoice_number"));
                    if (ref == null) ref = stringOrNull(itemRows.get(0).get("purchase_number"));
                    String header = "**" + itemRows.size() + " product(s)"
                            + (totalQty.compareTo(BigDecimal.ZERO) > 0 ? " (total qty: " + totalQty.stripTrailingZeros().toPlainString() + ")" : "")
                            + (ref != null ? " in " + ref : "") + "**\n\n";
                    return new OrchestratedResponse(
                            security.filterOutput(header + formatBusinessOutcomes(outcomes).text()),
                            List.of()
                    );
                }
            }
            return formatBusinessOutcomes(outcomes);
        }

        // Preserve failure/empty reporting
        boolean anySuccessWithRows = outcomes.stream()
                .anyMatch(o -> o.success() && o.result() != null && !o.result().rows().isEmpty());
        if (!anySuccessWithRows) {
            return formatBusinessOutcomes(outcomes);
        }

        List<Map<String, Object>> allRows = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (ExecutionOutcome o : outcomes) {
            if (!o.success()) {
                failures.add(o.errorMessage());
            } else if (o.result() != null && !o.result().rows().isEmpty()) {
                allRows.addAll(o.result().rows());
            }
        }

        StringBuilder sb = new StringBuilder();
        if (allRows.size() == 1) {
            sb.append(formatSingleRowFocus(allRows.get(0), focus));
        } else {
            sb.append(formatMultiRowFocus(allRows, focus));
        }
        if (!failures.isEmpty()) {
            sb.append("\n\nNote: ").append(String.join(" ", failures));
        }
        return new OrchestratedResponse(security.filterOutput(sb.toString().trim()), List.of());
    }

    private static boolean isSingleFieldOrComparisonFocus(AnswerFocus focus) {
        return switch (focus) {
            case AVAILABLE_QUANTITY, TOTAL_QUANTITY, QUARANTINE_QUANTITY, SCRAP_QUANTITY,
                 MINIMUM_STOCK, PURCHASE_PRICE, SELLING_PRICE, PRODUCT_CODE, PART_NUMBER,
                 BRAND, CATEGORY, STOCK_COMPARISON, OUTSTANDING_BALANCE, CONTACT_DETAILS -> true;
            default -> false;
        };
    }

    private static String formatSingleRowFocus(Map<String, Object> row, AnswerFocus focus) {
        String label = buildEntityLabel(row);
        String unit = stringOrNull(row.get("unit"));
        String unitSuffix = unit != null ? " " + unit : "";

        return switch (focus) {
            case AVAILABLE_QUANTITY -> {
                Object val = row.get("available_qty");
                yield val != null
                        ? "**" + label + ": " + formatScalar("available_qty", val) + unitSuffix + " available.**"
                        : "**" + label + "**: Available quantity is unavailable in the returned record.";
            }
            case TOTAL_QUANTITY -> {
                Object val = row.get("qty");
                yield val != null
                        ? "**" + label + ": " + formatScalar("qty", val) + unitSuffix + " total in stock.**"
                        : "**" + label + "**: Total quantity is unavailable.";
            }
            case QUARANTINE_QUANTITY -> {
                Object val = row.get("quarantine_qty");
                yield val != null
                        ? "**" + label + ": " + formatScalar("quarantine_qty", val) + unitSuffix + " in quarantine.**"
                        : "**" + label + "**: Quarantine quantity is unavailable.";
            }
            case SCRAP_QUANTITY -> {
                Object val = row.get("scrap_qty");
                yield val != null
                        ? "**" + label + ": " + formatScalar("scrap_qty", val) + unitSuffix + " in scrap.**"
                        : "**" + label + "**: Scrap quantity is unavailable.";
            }
            case MINIMUM_STOCK -> {
                Object val = row.get("minimum_stock");
                yield val != null
                        ? "**Minimum stock for " + label + " is " + formatScalar("minimum_stock", val) + unitSuffix + ".**"
                        : "**" + label + "**: Minimum stock is unavailable.";
            }
            case PURCHASE_PRICE -> {
                Object val = row.get("purchase_price");
                String perUnit = unit != null ? " per " + unit : "";
                yield val != null
                        ? "**The purchase price of " + label + " is " + formatScalar("purchase_price", val) + perUnit + ".**"
                        : "**" + label + "**: Purchase price is unavailable.";
            }
            case SELLING_PRICE -> {
                Object val = row.get("selling_price");
                String perUnit = unit != null ? " per " + unit : "";
                yield val != null
                        ? "**The selling price of " + label + " is " + formatScalar("selling_price", val) + perUnit + ".**"
                        : "**" + label + "**: Selling price is unavailable.";
            }
            case PRODUCT_CODE -> {
                Object val = row.get("product_code");
                yield val != null
                        ? "**Product code for " + label + " is " + val + ".**"
                        : "Product code is unavailable.";
            }
            case PART_NUMBER -> {
                Object val = row.get("part_no");
                yield val != null
                        ? "**Part number for " + label + " is " + val + ".**"
                        : "Part number is unavailable.";
            }
            case BRAND -> {
                Object val = row.get("brand");
                yield val != null
                        ? "**Brand for " + label + " is " + val + ".**"
                        : "**" + label + "**: Brand information is unavailable.";
            }
            case CATEGORY -> {
                Object val = row.get("category");
                yield val != null
                        ? "**Category for " + label + " is " + val + ".**"
                        : "**" + label + "**: Category information is unavailable.";
            }
            case STOCK_COMPARISON -> formatStockComparison(label, unitSuffix, row);
            case OUTSTANDING_BALANCE -> {
                Object val = row.get("outstanding_balance") != null ? row.get("outstanding_balance") : row.get("balance");
                yield val != null
                        ? "**Outstanding balance for " + label + " is " + formatScalar("balance", val) + ".**"
                        : "**" + label + "**: Outstanding balance is unavailable.";
            }
            case CONTACT_DETAILS -> {
                List<String> parts = new ArrayList<>();
                if (row.get("phone") != null) parts.add("Phone: " + row.get("phone"));
                if (row.get("email") != null) parts.add("Email: " + row.get("email"));
                if (row.get("address") != null) parts.add("Address: " + row.get("address"));
                yield parts.isEmpty()
                        ? "**" + label + "**: Contact details are unavailable."
                        : "**" + label + "** — " + String.join(" | ", parts);
            }
            default -> formatSingleRow("Details", row);
        };
    }

    private static String formatMultiRowFocus(List<Map<String, Object>> rows, AnswerFocus focus) {
        StringBuilder sb = new StringBuilder();
        int max = Math.min(rows.size(), 25);
        for (int i = 0; i < max; i++) {
            if (i > 0) sb.append('\n');
            sb.append(i + 1).append(". ").append(formatSingleRowFocus(rows.get(i), focus));
        }
        return sb.toString();
    }

    private static String formatStockComparison(String label, String unitSuffix, Map<String, Object> row) {
        BigDecimal avail = toBigDecimal(row.get("available_qty"));
        BigDecimal min = toBigDecimal(row.get("minimum_stock"));
        if (avail == null || min == null) {
            return "**" + label + "**: Cannot compare available stock and minimum stock because one or both values are unavailable.";
        }
        BigDecimal diff = avail.subtract(min);
        String diffLabel = diff.compareTo(BigDecimal.ZERO) >= 0 ? "Excess above minimum" : "Shortage below minimum";
        String statusNote = diff.compareTo(BigDecimal.ZERO) > 0
                ? "Stock is above the minimum threshold."
                : "Stock is at or below the minimum threshold.";
        return "**" + label + "**\n\n"
                + "- Available stock: " + avail.stripTrailingZeros().toPlainString() + unitSuffix + "\n"
                + "- Minimum stock: " + min.stripTrailingZeros().toPlainString() + unitSuffix + "\n"
                + "- " + diffLabel + ": " + diff.abs().stripTrailingZeros().toPlainString() + unitSuffix + "\n\n"
                + statusNote;
    }

    private static String buildEntityLabel(Map<String, Object> row) {
        String name = stringOrNull(row.get("name"));
        if (name == null) name = stringOrNull(row.get("customer_name"));
        if (name == null) name = stringOrNull(row.get("supplier_name"));
        String code = stringOrNull(row.get("product_code"));
        if (code == null) code = stringOrNull(row.get("customer_code"));
        if (code == null) code = stringOrNull(row.get("supplier_code"));
        if (code == null) code = stringOrNull(row.get("part_no"));
        if (name != null && code != null) return name + " (" + code + ")";
        if (name != null) return name;
        if (code != null) return code;
        return "Record";
    }

    private static String stringOrNull(Object value) {
        if (value == null) return null;
        String s = String.valueOf(value).trim();
        return s.isEmpty() ? null : s;
    }

    private static BigDecimal toBigDecimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal bd) return bd;
        if (value instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try {
            return new BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public OrchestratedResponse formatBusinessOutcomes(List<ExecutionOutcome> outcomes) {
        if (outcomes == null || outcomes.isEmpty()) {
            return new OrchestratedResponse("I couldn't find matching records for that request in the ERP database.", List.of());
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < outcomes.size(); i++) {
            ExecutionOutcome o = outcomes.get(i);
            if (i > 0) {
                sb.append("\n\n---\n\n");
            }
            if (!o.success()) {
                sb.append(o.errorMessage());
                continue;
            }
            ToolResult r = o.result();
            if (r.rows().isEmpty()) {
                sb.append(formatEmptyResult(r.description(), o.invocation()));
            } else if (r.rows().size() == 1) {
                sb.append(formatSingleRow(r.description(), r.rows().get(0)));
            } else {
                sb.append(formatMultiRows(r.description(), r.rows()));
            }
        }
        return new OrchestratedResponse(security.filterOutput(sb.toString().trim()), List.of());
    }

    public OrchestratedResponse formatRagAnswer(RagAnswer ragAnswer) {
        return new OrchestratedResponse(security.filterOutput(ragAnswer.text()), ragAnswer.citations());
    }

    public OrchestratedResponse formatText(String rawText) {
        String safe = StringUtils.hasText(rawText)
                ? rawText.trim()
                : "I couldn't generate a response. Please try again.";
        return new OrchestratedResponse(security.filterOutput(safe), List.of());
    }

    private static String formatEmptyResult(String description, ToolInvocation inv) {
        StringBuilder msg = new StringBuilder("No records found for **").append(description).append("**");
        if (inv != null) {
            if (inv.searchTerm() != null && !inv.searchTerm().isBlank()) {
                msg.append(" matching '").append(inv.searchTerm()).append('\'');
            }
            if (inv.dateFrom() != null && inv.dateTo() != null) {
                msg.append(" for period ").append(inv.dateFrom()).append(" to ").append(inv.dateTo());
            } else if (inv.dateFrom() != null) {
                msg.append(" from ").append(inv.dateFrom());
            }
        }
        msg.append('.');
        return msg.toString();
    }

    private static String formatSingleRow(String title, Map<String, Object> row) {
        StringBuilder sb = new StringBuilder("**").append(title).append("**\n\n");
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            String label = humanize(entry.getKey());
            if (!label.isEmpty()) {
                sb.append("- ").append(label).append(": ").append(formatScalar(entry.getKey(), entry.getValue())).append('\n');
            }
        }
        return sb.toString().trim();
    }

    private static String formatMultiRows(String title, List<Map<String, Object>> rows) {
        StringBuilder sb = new StringBuilder("**").append(title).append("** (").append(rows.size()).append(" records)\n\n");
        int max = Math.min(rows.size(), 25);
        for (int i = 0; i < max; i++) {
            Map<String, Object> row = rows.get(i);
            sb.append(i + 1).append(". ");
            boolean first = true;
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                if (entry.getValue() == null) {
                    continue;
                }
                String label = humanize(entry.getKey());
                if (label.isEmpty()) {
                    continue;
                }
                if (!first) {
                    sb.append(" | ");
                }
                sb.append(label).append(": ").append(formatScalar(entry.getKey(), entry.getValue()));
                first = false;
            }
            sb.append('\n');
        }
        if (rows.size() > max) {
            sb.append("\nShowing first ").append(max).append(" of ").append(rows.size()).append(" records.");
        }
        return sb.toString().trim();
    }

    private static String humanize(String key) {
        if (key == null) return "";
        String label = key.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('_', ' ').trim();
        return label.isEmpty() ? "" : Character.toUpperCase(label.charAt(0)) + label.substring(1);
    }

    private static String formatScalar(String key, Object value) {
        if (value instanceof BigDecimal bd) {
            String lowerKey = key == null ? "" : key.toLowerCase(Locale.ROOT);
            if (lowerKey.contains("total") || lowerKey.contains("amount") || lowerKey.contains("price")
                    || lowerKey.contains("value") || lowerKey.contains("balance") || lowerKey.contains("debit")
                    || lowerKey.contains("credit")) {
                return NumberFormat.getCurrencyInstance(INDIA).format(bd);
            }
            return bd.stripTrailingZeros().toPlainString();
        }
        return String.valueOf(value).trim();
    }
}
