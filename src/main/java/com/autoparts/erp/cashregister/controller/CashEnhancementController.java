package com.autoparts.erp.cashregister.controller;

import com.autoparts.erp.cashregister.service.CashEnhancementService;
import com.autoparts.erp.common.dto.ApiResponse;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/cash-registers")
public class CashEnhancementController {

    private final CashEnhancementService cashEnhancementService;

    public CashEnhancementController(CashEnhancementService cashEnhancementService) {
        this.cashEnhancementService = cashEnhancementService;
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/movement-categories")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listCategories(
            @RequestParam(required = false) String direction,
            @RequestParam(defaultValue = "true") boolean activeOnly) {
        return ResponseEntity.ok(ApiResponse.success(
            cashEnhancementService.listCategories(direction, activeOnly),
            "Cash movement categories fetched"
        ));
    }

    @RequiresPermission("CASH_REGISTER.MANAGE")
    @PostMapping("/movement-categories")
    public ResponseEntity<ApiResponse<Map<String, Object>>> createCategory(@RequestBody Map<String, Object> body) {
        String name = (String) body.get("name");
        String direction = (String) body.get("direction");
        String description = (String) body.get("description");
        String classification = (String) body.get("accountingClassification");
        return ResponseEntity.ok(ApiResponse.success(
            cashEnhancementService.createCategory(name, direction, description, classification, null),
            "Cash movement category created"
        ));
    }

    @RequiresPermission("CASH_REGISTER.MANAGE")
    @PutMapping("/movement-categories/{id}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateCategory(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        String name = (String) body.get("name");
        String description = (String) body.get("description");
        String classification = (String) body.get("accountingClassification");
        Boolean active = body.get("active") != null ? Boolean.valueOf(body.get("active").toString()) : null;
        return ResponseEntity.ok(ApiResponse.success(
            cashEnhancementService.updateCategory(id, name, description, classification, active),
            "Cash movement category updated"
        ));
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/denominations")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listDenominations(
            @RequestParam(defaultValue = "true") boolean activeOnly) {
        return ResponseEntity.ok(ApiResponse.success(
            cashEnhancementService.listDenominations(activeOnly),
            "Supported denominations fetched"
        ));
    }

    @RequiresPermission("CASH_REGISTER.MANAGE")
    @PostMapping("/denominations")
    public ResponseEntity<ApiResponse<Map<String, Object>>> addDenomination(@RequestBody Map<String, Object> body) {
        BigDecimal value = new BigDecimal(body.get("denominationValue").toString());
        String label = (String) body.get("label");
        return ResponseEntity.ok(ApiResponse.success(
            cashEnhancementService.addDenomination(value, label),
            "Denomination added"
        ));
    }

    public record ReconciliationSubmitRequest(
            Long sessionId,
            BigDecimal openingCashBalance,
            BigDecimal totalCashReceived,
            BigDecimal totalCashPaidOut,
            List<CashEnhancementService.DenominationCountInput> denominations,
            String explanation
    ) {}

    @RequiresPermission("CASH_REGISTER.VIEW")
    @PostMapping("/reconciliations")
    public ResponseEntity<ApiResponse<Map<String, Object>>> submitReconciliation(
            @RequestBody ReconciliationSubmitRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
            cashEnhancementService.submitDenominationReconciliation(
                request.sessionId(),
                request.openingCashBalance(),
                request.totalCashReceived(),
                request.totalCashPaidOut(),
                request.denominations(),
                request.explanation(),
                null
            ),
            "Cash reconciliation recorded"
        ));
    }

    @RequiresPermission("CASH_REGISTER.VIEW")
    @GetMapping("/reconciliations")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listReconciliations() {
        return ResponseEntity.ok(ApiResponse.success(
            cashEnhancementService.listReconciliations(),
            "Cash reconciliations fetched"
        ));
    }

    @RequiresPermission("CASH_REGISTER.MANAGE")
    @PostMapping("/reconciliations/{id}/approve")
    public ResponseEntity<ApiResponse<Map<String, Object>>> approveReconciliation(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(
            cashEnhancementService.approveReconciliation(id, null),
            "Cash reconciliation approved"
        ));
    }
}
