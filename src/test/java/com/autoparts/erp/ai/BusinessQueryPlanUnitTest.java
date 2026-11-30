package com.autoparts.erp.ai;

import com.autoparts.erp.ai.business.BusinessOperation;
import com.autoparts.erp.ai.business.BusinessQueryPlan;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class BusinessQueryPlanUnitTest {

    @Test
    void normalizesSearchAndPaymentMethod() {
        var plan = new BusinessQueryPlan(
                BusinessOperation.SALES_SUMMARY,
                "  invoice-123  ",
                null,
                null,
                " cash ",
                20
        );

        assertEquals("invoice-123", plan.searchTerm());
        assertEquals("CASH", plan.paymentMethod());
    }

    @Test
    void rejectsInvalidLimitAndLongDateRange() {
        assertThrows(IllegalArgumentException.class,
                () -> new BusinessQueryPlan(
                        BusinessOperation.PRODUCT_SEARCH, "", null, null, "", 0
                ));

        assertThrows(IllegalArgumentException.class,
                () -> new BusinessQueryPlan(
                        BusinessOperation.SALES_SUMMARY, "",
                        LocalDate.of(2020, 1, 1),
                        LocalDate.of(2023, 1, 2), "", 10
                ));
    }

    @Test
    void rejectsReversedDatesAndControlCharacters() {
        assertThrows(IllegalArgumentException.class,
                () -> new BusinessQueryPlan(
                        BusinessOperation.SALES_SUMMARY, "",
                        LocalDate.of(2026, 2, 1),
                        LocalDate.of(2026, 1, 1), "", 10
                ));

        assertThrows(IllegalArgumentException.class,
                () -> new BusinessQueryPlan(
                        BusinessOperation.PRODUCT_SEARCH, "part\nnumber",
                        null, null, "", 10
                ));
    }

    @Test
    void unsupportedOperationCannotCarrySearchOrPaymentFilters() {
        var plan = new BusinessQueryPlan(
                BusinessOperation.UNSUPPORTED, "private", null, null, "cash", 10
        );

        assertEquals("", plan.searchTerm());
        assertEquals("", plan.paymentMethod());
    }
}
