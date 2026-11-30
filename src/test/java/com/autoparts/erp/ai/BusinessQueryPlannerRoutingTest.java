package com.autoparts.erp.ai;

import com.autoparts.erp.ai.business.BusinessOperation;
import com.autoparts.erp.ai.business.BusinessQueryPlan;
import com.autoparts.erp.ai.business.BusinessQueryPlanner;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies deterministic routing for explicitly phrased ERP requests.
 * These routes must not depend on the LLM correctly classifying the request.
 */
class BusinessQueryPlannerRoutingTest {

    private final BusinessQueryPlanner planner =
            new BusinessQueryPlanner(null, new ObjectMapper());

    @Test
    void routesExactProductStockCodeToInventoryLookup() {
        BusinessQueryPlan plan = planner.plan("Show the current stock of GAP-000001", "");

        assertThat(plan.operation()).isEqualTo(BusinessOperation.STOCK_LOOKUP);
        assertThat(plan.searchTerm()).isEqualTo("GAP-000001");
    }

    @Test
    void extractsPartNumberInsteadOfLeadingCommandWord() {
        BusinessQueryPlan plan = planner.plan("Show the current stock of BP-FRONT-001", "");

        assertThat(plan.operation()).isEqualTo(BusinessOperation.STOCK_LOOKUP);
        assertThat(plan.searchTerm()).isEqualTo("BP-FRONT-001");
    }

    @Test
    void routesExactStockLookupWhenIdentifierAppearsAtEndOfSentence() {
        BusinessQueryPlan plan = planner.plan("What is the available stock for GAP-000001?", "");

        assertThat(plan.operation()).isEqualTo(BusinessOperation.STOCK_LOOKUP);
        assertThat(plan.searchTerm()).isEqualTo("GAP-000001");
    }

    @Test
    void routesLowStockSeparatelyFromExactStockLookup() {
        assertThat(planner.plan("Show low stock products", "").operation())
                .isEqualTo(BusinessOperation.LOW_STOCK);
    }

    @Test
    void routesSalesAndPurchaseQuestions() {
        assertThat(planner.plan("Show sales this month", "").operation())
                .isEqualTo(BusinessOperation.SALES_SUMMARY);
        assertThat(planner.plan("Show purchase invoices", "").operation())
                .isEqualTo(BusinessOperation.PURCHASE_SEARCH);
    }

    @Test
    void routesLedgerAndMasterDataQuestions() {
        assertThat(planner.plan("Show customer ledger", "").operation())
                .isEqualTo(BusinessOperation.CUSTOMER_LEDGER);
        assertThat(planner.plan("Show supplier statement", "").operation())
                .isEqualTo(BusinessOperation.SUPPLIER_LEDGER);
        assertThat(planner.plan("List product brands", "").operation())
                .isEqualTo(BusinessOperation.BRAND_LIST);
        assertThat(planner.plan("List product categories", "").operation())
                .isEqualTo(BusinessOperation.CATEGORY_LIST);
    }

    @Test
    void routesAdminAndReportingQuestions() {
        assertThat(planner.plan("List roles", "").operation())
                .isEqualTo(BusinessOperation.ROLE_LIST);
        assertThat(planner.plan("Show permissions", "").operation())
                .isEqualTo(BusinessOperation.PERMISSION_LIST);
        assertThat(planner.plan("Show company settings", "").operation())
                .isEqualTo(BusinessOperation.SETTINGS_SUMMARY);
        assertThat(planner.plan("Show business analytics dashboard", "").operation())
                .isEqualTo(BusinessOperation.REPORTS_OVERVIEW);
    }

    @Test
    void keepsUnknownQuestionsUnsupported() {
        assertThat(planner.plan("Tell me a joke", "").operation())
                .isEqualTo(BusinessOperation.UNSUPPORTED);
    }
}
