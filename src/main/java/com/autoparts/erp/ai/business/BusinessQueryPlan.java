package com.autoparts.erp.ai.business;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;

/**
 * Validated, bounded description of one allow-listed ERP read operation.
 *
 * <p>This object is not SQL. All SQL remains fixed and selected by
 * {@link BusinessOperation}.</p>
 */
public record BusinessQueryPlan(
        BusinessOperation operation,
        String searchTerm,
        LocalDate dateFrom,
        LocalDate dateTo,
        String paymentMethod,
        int limit
) {
    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 100;
    private static final int MAX_SEARCH_TERM_LENGTH = 120;
    private static final int MAX_PAYMENT_METHOD_LENGTH = 40;

    public BusinessQueryPlan {
        operation = Objects.requireNonNull(operation, "operation is required");

        searchTerm = normalize(searchTerm);
        paymentMethod = normalize(paymentMethod).toUpperCase(Locale.ROOT);

        if (searchTerm.length() > MAX_SEARCH_TERM_LENGTH) {
            throw new IllegalArgumentException("Search term is too long");
        }
        if (paymentMethod.length() > MAX_PAYMENT_METHOD_LENGTH) {
            throw new IllegalArgumentException("Payment method is too long");
        }
        if (containsControlCharacters(searchTerm)
                || containsControlCharacters(paymentMethod)) {
            throw new IllegalArgumentException("Query parameters contain invalid characters");
        }

        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        }

        if (dateFrom != null && dateTo != null) {
            if (dateFrom.isAfter(dateTo)) {
                throw new IllegalArgumentException("dateFrom must not be after dateTo");
            }
            if (dateFrom.plusYears(2).isBefore(dateTo)) {
                throw new IllegalArgumentException("Date range cannot exceed two years");
            }
        }

        if (operation == BusinessOperation.UNSUPPORTED) {
            // UNSUPPORTED is a valid classifier result, but it must never be executable.
            searchTerm = "";
            paymentMethod = "";
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean containsControlCharacters(String value) {
        return value.chars().anyMatch(Character::isISOControl);
    }
}
