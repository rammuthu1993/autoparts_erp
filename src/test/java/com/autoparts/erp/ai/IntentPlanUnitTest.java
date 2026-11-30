package com.autoparts.erp.ai;

import com.autoparts.erp.ai.intelligence.IntentKind;
import com.autoparts.erp.ai.intelligence.IntentPlan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IntentPlanUnitTest {

    @Test
    void defaultsNullFieldsAndCopiesDomainList() {
        var mutable = new ArrayList<>(List.of(" SALES ", "sales", "Inventory"));
        var plan = new IntentPlan(null, null, mutable, null);
        mutable.add("customer");

        assertEquals(IntentKind.GENERAL, plan.kind());
        assertEquals("", plan.summary());
        assertEquals(List.of("sales", "inventory"), plan.requestedDomains());
        assertEquals("", plan.clarificationQuestion());
    }

    @Test
    void boundsSummaryDomainsAndClarification() {
        var domains = List.of("a", "b", "c", "d", "e", "f");
        var plan = new IntentPlan(
                IntentKind.ERP_DATA,
                "s".repeat(600),
                domains,
                "q".repeat(600)
        );

        assertEquals(500, plan.summary().length());
        assertEquals(5, plan.requestedDomains().size());
        assertEquals(500, plan.clarificationQuestion().length());
    }

    @Test
    void rejectsMutationOfReturnedDomainList() {
        var plan = new IntentPlan(IntentKind.KNOWLEDGE, "", List.of("policy"), "");
        assertThrows(UnsupportedOperationException.class,
                () -> plan.requestedDomains().add("sales"));
    }
}
