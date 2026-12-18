package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.enums.AnswerFocus;
import com.autoparts.erp.ai.model.ConversationState;
import com.autoparts.erp.ai.model.ExecutionOutcome;
import com.autoparts.erp.ai.model.ToolInvocation;
import com.autoparts.erp.ai.model.ToolResult;
import com.autoparts.erp.ai.model.UnderstandingResult;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Resolves contextual follow-up references, detects ambiguous multi-entity references,
 * and determines whether a follow-up can be answered directly from cached context
 * without redundant database queries.
 */
@Service
public class ConversationContextResolver {

    private static final Pattern PLURAL_REFERENCE = Pattern.compile(
            "(?i)\\b(their|them|those|these|all|each|every|both|ones)\\b"
    );
    private static final Pattern SINGULAR_REFERENCE = Pattern.compile(
            "(?i)\\b(it|its|this|that|above product|above customer|above supplier|same product|same customer)\\b"
    );

    public record ResolutionResult(
            boolean answerableFromContext,
            String clarificationMessage,
            List<ExecutionOutcome> contextOutcomes,
            List<String> resolvedEntityTokens
    ) {
        public static ResolutionResult executeTools(List<String> entityTokens) {
            return new ResolutionResult(false, null, List.of(), entityTokens);
        }

        public static ResolutionResult fromContext(List<ExecutionOutcome> outcomes, List<String> entityTokens) {
            return new ResolutionResult(true, null, outcomes, entityTokens);
        }

        public static ResolutionResult clarify(String message, List<String> entityTokens) {
            return new ResolutionResult(false, message, List.of(), entityTokens);
        }
    }

    public ResolutionResult resolve(
            String question,
            UnderstandingResult understanding,
            ConversationState state
    ) {
        if (!understanding.followUp() || state == null || state.lastToolName() == null) {
            return ResolutionResult.executeTools(List.of());
        }

        List<String> entities = state.lastEntityTokens() != null && !state.lastEntityTokens().isEmpty()
                ? state.lastEntityTokens()
                : (state.lastEntityToken() != null && !state.lastEntityToken().isBlank()
                ? List.of(state.lastEntityToken())
                : List.of());

        String lower = question == null ? "" : question.toLowerCase(Locale.ROOT);

        // If previous result returned multiple entities and user used a singular pronoun without plural/all
        if (entities.size() > 1
                && SINGULAR_REFERENCE.matcher(lower).find()
                && !PLURAL_REFERENCE.matcher(lower).find()
                && !understanding.comparisonRequested()) {
            String preview = String.join(", ", entities.subList(0, Math.min(5, entities.size())));
            String suffix = entities.size() > 5 ? " (and " + (entities.size() - 5) + " more)" : "";
            return ResolutionResult.clarify(
                    "Your previous query returned multiple items (" + preview + suffix
                            + "). Please specify which one you mean, or ask about all of them (e.g., \"show their details\").",
                    entities
            );
        }

        // Check if previous result rows already contain all fields needed for the requested AnswerFocus
        // without needing a fresh database query (for non-volatile metadata or same-turn stock details)
        List<Map<String, Object>> prevRows = state.lastResultRows();
        if (prevRows != null && !prevRows.isEmpty()
                && understanding.answerFocus() != AnswerFocus.COMPARISON
                && canAnswerFromCachedRows(understanding.answerFocus(), state.lastToolName(), prevRows)) {
            ExecutionOutcome syntheticOutcome = new ExecutionOutcome(
                    new ToolInvocation(state.lastToolName(), state.lastSearchTerm(), state.lastDateFrom(), state.lastDateTo(), "", state.lastLimit()),
                    new ToolResult(state.lastToolName(), state.lastDomain(), "Context from previous result", prevRows),
                    null
            );
            return ResolutionResult.fromContext(List.of(syntheticOutcome), entities);
        }

        return ResolutionResult.executeTools(entities);
    }

    private static boolean canAnswerFromCachedRows(
            AnswerFocus focus,
            String lastToolName,
            List<Map<String, Object>> rows
    ) {
        if (focus == null || rows.isEmpty()) {
            return false;
        }
        Set<String> keys = rows.get(0).keySet();
        return switch (focus) {
            case BRAND -> keys.contains("brand");
            case CATEGORY -> keys.contains("category");
            case PRODUCT_CODE -> keys.contains("product_code");
            case PART_NUMBER -> keys.contains("part_no");
            case PURCHASE_PRICE -> keys.contains("purchase_price");
            case SELLING_PRICE -> keys.contains("selling_price");
            case COMPLETE_DETAILS -> "STOCK_LOOKUP".equals(lastToolName) || "PRODUCT_SEARCH".equals(lastToolName);
            case CONTACT_DETAILS -> keys.contains("phone") || keys.contains("email");
            case OUTSTANDING_BALANCE -> keys.contains("outstanding_balance") || keys.contains("balance");
            case MINIMUM_STOCK -> keys.contains("minimum_stock");
            case QUARANTINE_QUANTITY -> keys.contains("quarantine_qty");
            case SCRAP_QUANTITY -> keys.contains("scrap_qty");
            case TOTAL_QUANTITY -> keys.contains("qty");
            case STOCK_COMPARISON -> keys.contains("available_qty") && keys.contains("minimum_stock");
            // AVAILABLE_QUANTITY always executes a fresh STOCK_LOOKUP if previous tool was not STOCK_LOOKUP
            case AVAILABLE_QUANTITY -> "STOCK_LOOKUP".equals(lastToolName) && keys.contains("available_qty");
            default -> false;
        };
    }
}
