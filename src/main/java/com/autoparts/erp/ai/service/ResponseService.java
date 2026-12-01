package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.rag.RagService;
import com.autoparts.erp.ai.security.AiSecurityService;
import com.autoparts.erp.ai.tools.BusinessTools;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.text.NumberFormat;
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

    public OrchestratedResponse formatBusinessOutcomes(List<ToolExecutionService.ExecutionOutcome> outcomes) {
        if (outcomes == null || outcomes.isEmpty()) {
            return new OrchestratedResponse("I couldn't find matching records for that request in the ERP database.", List.of());
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < outcomes.size(); i++) {
            ToolExecutionService.ExecutionOutcome o = outcomes.get(i);
            if (i > 0) {
                sb.append("\n\n---\n\n");
            }
            if (!o.success()) {
                sb.append(o.errorMessage());
                continue;
            }
            BusinessTools.ToolResult r = o.result();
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

    public OrchestratedResponse formatRagAnswer(RagService.RagAnswer ragAnswer) {
        return new OrchestratedResponse(security.filterOutput(ragAnswer.text()), ragAnswer.citations());
    }

    public OrchestratedResponse formatText(String rawText) {
        String safe = StringUtils.hasText(rawText)
                ? rawText.trim()
                : "I couldn't generate a response. Please try again.";
        return new OrchestratedResponse(security.filterOutput(safe), List.of());
    }

    private static String formatEmptyResult(String description, BusinessTools.ToolInvocation inv) {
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

    public record OrchestratedResponse(String text, List<RagService.Citation> citations) {
    }
}
