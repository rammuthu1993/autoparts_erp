package com.autoparts.erp.ai.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.autoparts.erp.ai.model.AiDomain;
import com.autoparts.erp.ai.model.AiIntentPlan;
import com.autoparts.erp.ai.model.AiOperation;
import com.autoparts.erp.ai.model.AiOperationResult;
import com.autoparts.erp.ai.enums.ClassificationSource;

class BusinessResponseFormatterTest {

    private final BusinessResponseFormatter formatter = new BusinessResponseFormatter();

    private AiIntentPlan plan(AiOperation operation) {
        return new AiIntentPlan(AiDomain.SUPPLIER, operation, "How many suppliers?", "",
                List.of(), null, null, null, null, List.of(), Map.of(),
                null, null, null, List.of(), false,
                ClassificationSource.DETERMINISTIC, 1.0, false, null, null);
    }

    @Test
    void formatsSupplierCountAsVerifiedToolValue() {
        String response = formatter.format(plan(AiOperation.SUPPLIER_COUNT),
                AiOperationResult.success(AiOperation.SUPPLIER_COUNT, 42L));
        assertTrue(response.contains("Total suppliers: 42"));
    }

    @Test
    void formatsCustomerCountAsVerifiedToolValue() {
        String response = formatter.format(plan(AiOperation.CUSTOMER_COUNT),
                AiOperationResult.success(AiOperation.CUSTOMER_COUNT, 17L));
        assertTrue(response.contains("Total customers: 17"));
    }
}
