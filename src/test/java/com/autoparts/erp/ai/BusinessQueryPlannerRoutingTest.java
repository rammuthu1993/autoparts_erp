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
    void routesNaturalLanguageRunningLowStockQuestionToLowStockOperation() {
        BusinessQueryPlan plan = planner.plan(
                "Which products are running low on stock?",
                "USER: Show the current stock of GAP-000001"
        );

        assertThat(plan.operation()).isEqualTo(BusinessOperation.LOW_STOCK);
    }

    @Test
    void routesLowOnStockVariantsToLowStockOperation() {
        assertThat(planner.plan("Which items are low on stock?", "").operation())
                .isEqualTo(BusinessOperation.LOW_STOCK);
        assertThat(planner.plan("Which products are running out of stock?", "").operation())
                .isEqualTo(BusinessOperation.LOW_STOCK);
        assertThat(planner.plan("Show products below minimum stock", "").operation())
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
    void currentExplicitProductIdentifierOverridesOlderConversationProduct() {
        String history = """
                USER: Show the current stock of GAP-000001
                ASSISTANT: **Brake Pad (Front)** ( GAP-000001 )
                - Part number: BP-FRONT-001
                - Current stock: 69 PCS
                """;

        BusinessQueryPlan plan = planner.plan(
                "Show the current stock of GAP-000003",
                history
        );

        assertThat(plan.operation()).isEqualTo(BusinessOperation.STOCK_LOOKUP);
        assertThat(plan.searchTerm()).isEqualTo("GAP-000003");
    }

    @Test
    void resolvesMinimumStockFollowUpFromPreviousProductContext() {
        String history = """
                USER: Show the current stock of GAP-000001
                ASSISTANT: **Brake Pad (Front)** ( GAP-000001 )
                - Part number: BP-FRONT-001
                - Current stock: 69 PCS
                - Available stock: 69 PCS
                - Minimum stock: 3 PCS
                """;

        BusinessQueryPlan plan = planner.plan("tell minimum stock", history);

        assertThat(plan.operation()).isEqualTo(BusinessOperation.STOCK_LOOKUP);
        assertThat(plan.searchTerm()).isEqualTo("BP-FRONT-001");
    }

    @Test
    void doesNotResolveProductFollowUpWithoutPriorProductIdentifier() {
        BusinessQueryPlan plan = planner.plan("tell minimum stock", "USER: Hello");

        assertThat(plan.operation()).isEqualTo(BusinessOperation.UNSUPPORTED);
    }

    @Test
    void resolvesAvailableStockFollowUpFromPreviousProductContext() {
        BusinessQueryPlan plan = planner.plan(
                "how much available?",
                "USER: Show current stock of GAP-000001"
        );

        assertThat(plan.operation()).isEqualTo(BusinessOperation.STOCK_LOOKUP);
        assertThat(plan.searchTerm()).isEqualTo("GAP-000001");
    }

    @Test
    void routesSupplierCountAsIndependentDomainQuestion() {
        BusinessQueryPlan plan = planner.plan(
                "how many suppliers available?",
                "USER: Show current stock of GAP-000003\nASSISTANT: Brake shoe stock 49 PCS"
        );

        assertThat(plan.operation()).isEqualTo(BusinessOperation.SUPPLIER_COUNT);
    }

    @Test
    void appliesThisWeekDateRangeToSalesLedger() {
        BusinessQueryPlan plan = planner.plan("this week sales ledger amount", "");
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        java.time.LocalDate monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(
                java.time.DayOfWeek.MONDAY));

        assertThat(plan.operation()).isEqualTo(BusinessOperation.SALES_LEDGER);
        assertThat(plan.dateFrom()).isEqualTo(monday);
        assertThat(plan.dateTo()).isEqualTo(today);
    }

    @Test
    void leavesGenericLedgerAmountQuestionUnclassifiedForClarification() {
        BusinessQueryPlan plan = planner.plan("this week ledgers amount?", "");
        assertThat(plan.operation()).isEqualTo(BusinessOperation.UNSUPPORTED);
    }

    @Test
    void keepsUnknownQuestionsUnsupported() {
        assertThat(planner.plan("Tell me a joke", "").operation())
                .isEqualTo(BusinessOperation.UNSUPPORTED);
    }

    @Test
    void routesExplicitPurchaseNumberToPurchaseSearch() {
        BusinessQueryPlan plan = planner.plan("find purchase no PUR-00000005", "");
        assertThat(plan.operation()).isEqualTo(BusinessOperation.PURCHASE_SEARCH);
        assertThat(plan.searchTerm()).isEqualTo("PUR-00000005");
    }

    @Test
    void resolvesDiscountFollowUpAgainstMostRecentPurchaseInConversation() {
        String history = """
                USER: find purchase no PUR-00000005
                ASSISTANT: Purchase summary for PUR-00000005
                - purchase_total: 44386.00
                - discount_total: 300.00
                """;
        BusinessQueryPlan plan = planner.plan("discount for this?", history);
        assertThat(plan.operation()).isEqualTo(BusinessOperation.PURCHASE_SEARCH);
        assertThat(plan.searchTerm()).isEqualTo("PUR-00000005");
    }

    @Test
    void currentPurchaseNumberOverridesOlderPurchaseInHistory() {
        BusinessQueryPlan plan = planner.plan("show PUR-00000008 discount", 
                "USER: find purchase no PUR-00000005");
        assertThat(plan.operation()).isEqualTo(BusinessOperation.PURCHASE_SEARCH);
        assertThat(plan.searchTerm()).isEqualTo("PUR-00000008");
    }

}
