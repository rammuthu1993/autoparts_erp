package com.autoparts.erp.cashregister.service;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

@Service
public class CashEnhancementService {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public CashEnhancementService(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // --- 1. Configurable Cash Movement Categories ---

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listCategories(String direction, boolean activeOnly) {
        StringBuilder sql = new StringBuilder("""
            SELECT id, name, direction, description, accounting_classification, active, created_by, created_at, updated_at
            FROM cash_movement_categories
            WHERE 1=1
            """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (direction != null && !direction.isBlank()) {
            sql.append(" AND direction = :direction");
            params.addValue("direction", direction.trim().toUpperCase());
        }
        if (activeOnly) {
            sql.append(" AND active = TRUE");
        }
        sql.append(" ORDER BY direction ASC, name ASC");
        return jdbcTemplate.queryForList(sql.toString(), params);
    }

    @Transactional
    public Map<String, Object> createCategory(String name, String direction, String description, String accountingClassification, Long userId) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Category name is required");
        }
        String dir = direction != null ? direction.trim().toUpperCase() : "";
        if (!"IN".equals(dir) && !"OUT".equals(dir)) {
            throw new IllegalArgumentException("Direction must be IN or OUT");
        }
        String classification = (accountingClassification != null && !accountingClassification.isBlank())
            ? accountingClassification.trim().toUpperCase()
            : "BUSINESS_OPERATING";

        return jdbcTemplate.queryForMap("""
            INSERT INTO cash_movement_categories (name, direction, description, accounting_classification, active, created_by)
            VALUES (:name, :direction, :description, :classification, TRUE, :createdBy)
            RETURNING id, name, direction, description, accounting_classification, active, created_by, created_at, updated_at
            """, new MapSqlParameterSource()
                .addValue("name", name.trim())
                .addValue("direction", dir)
                .addValue("description", description)
                .addValue("classification", classification)
                .addValue("createdBy", userId));
    }

    @Transactional
    public Map<String, Object> updateCategory(Long id, String name, String description, String accountingClassification, Boolean active) {
        return jdbcTemplate.queryForMap("""
            UPDATE cash_movement_categories
            SET name = COALESCE(:name, name),
                description = COALESCE(:description, description),
                accounting_classification = COALESCE(:classification, accounting_classification),
                active = COALESCE(:active, active),
                updated_at = CURRENT_TIMESTAMP
            WHERE id = :id
            RETURNING id, name, direction, description, accounting_classification, active, created_by, created_at, updated_at
            """, new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("name", name != null && !name.isBlank() ? name.trim() : null)
                .addValue("description", description)
                .addValue("classification", accountingClassification != null && !accountingClassification.isBlank() ? accountingClassification.trim().toUpperCase() : null)
                .addValue("active", active));
    }

    // --- 2. Supported Denominations ---

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listDenominations(boolean activeOnly) {
        String sql = activeOnly
            ? "SELECT id, denomination_value, label, active, sort_order FROM cash_denominations WHERE active = TRUE ORDER BY sort_order ASC, denomination_value ASC"
            : "SELECT id, denomination_value, label, active, sort_order FROM cash_denominations ORDER BY sort_order ASC, denomination_value ASC";
        return jdbcTemplate.queryForList(sql, new MapSqlParameterSource());
    }

    @Transactional
    public Map<String, Object> addDenomination(BigDecimal value, String label) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Denomination value must be positive");
        }
        String safeLabel = (label != null && !label.isBlank()) ? label.trim() : "₹" + value.stripTrailingZeros().toPlainString();
        return jdbcTemplate.queryForMap("""
            INSERT INTO cash_denominations (denomination_value, label, active, sort_order)
            VALUES (:val, :label, TRUE, 99)
            ON CONFLICT (denomination_value) DO UPDATE SET active = TRUE, label = EXCLUDED.label
            RETURNING id, denomination_value, label, active, sort_order
            """, new MapSqlParameterSource()
                .addValue("val", value.setScale(2, RoundingMode.HALF_UP))
                .addValue("label", safeLabel));
    }

    // --- 3. Denomination-based Cash Reconciliation ---

    public record DenominationCountInput(BigDecimal denominationValue, int noteCount) {}

    @Transactional
    public Map<String, Object> submitDenominationReconciliation(
            Long sessionId,
            BigDecimal openingCashBalance,
            BigDecimal totalCashReceived,
            BigDecimal totalCashPaidOut,
            List<DenominationCountInput> denominations,
            String explanation,
            Long performedByUserId) {

        if (denominations == null || denominations.isEmpty()) {
            throw new IllegalArgumentException("Denomination counts are required for physical cash reconciliation");
        }

        // Prevent duplicate reconciliation for the same session
        if (sessionId != null) {
            Integer existingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cash_opening_reconciliations WHERE session_id = :sessionId AND reconciliation_type = 'CLOSING'",
                new MapSqlParameterSource("sessionId", sessionId),
                Integer.class
            );
            if (existingCount != null && existingCount > 0) {
                throw new IllegalStateException("Closing reconciliation already exists for this session");
            }
        }

        BigDecimal opening = openingCashBalance != null ? openingCashBalance : BigDecimal.ZERO;
        BigDecimal received = totalCashReceived != null ? totalCashReceived : BigDecimal.ZERO;
        BigDecimal paidOut = totalCashPaidOut != null ? totalCashPaidOut : BigDecimal.ZERO;
        BigDecimal expectedClosing = opening.add(received).subtract(paidOut).setScale(2, RoundingMode.HALF_UP);

        BigDecimal actualCounted = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (DenominationCountInput d : denominations) {
            if (d.noteCount() < 0) {
                throw new IllegalArgumentException("Note count cannot be negative");
            }
            BigDecimal sub = d.denominationValue().multiply(BigDecimal.valueOf(d.noteCount())).setScale(2, RoundingMode.HALF_UP);
            actualCounted = actualCounted.add(sub);
        }

        BigDecimal difference = actualCounted.subtract(expectedClosing).setScale(2, RoundingMode.HALF_UP);
        String status = difference.compareTo(BigDecimal.ZERO) == 0 ? "EXACT"
            : (difference.compareTo(BigDecimal.ZERO) > 0 ? "EXCESS" : "SHORTAGE");

        if (difference.compareTo(BigDecimal.ZERO) != 0 && (explanation == null || explanation.isBlank())) {
            throw new IllegalArgumentException("Explanation is required when there is a cash excess or shortage");
        }

        Long reconId = jdbcTemplate.queryForObject("""
            INSERT INTO cash_opening_reconciliations (
                session_id, expected_amount, counted_amount, variance_amount,
                status, reason, performed_by,
                opening_cash_balance, total_cash_received, total_cash_paid_out, reconciliation_type
            ) VALUES (
                :sessionId, :expected, :counted, :variance,
                :status, :reason, :performedBy,
                :opening, :received, :paidOut, 'CLOSING'
            )
            RETURNING id
            """, new MapSqlParameterSource()
                .addValue("sessionId", sessionId)
                .addValue("expected", expectedClosing)
                .addValue("counted", actualCounted)
                .addValue("variance", difference)
                .addValue("status", status)
                .addValue("reason", explanation)
                .addValue("performedBy", performedByUserId)
                .addValue("opening", opening)
                .addValue("received", received)
                .addValue("paidOut", paidOut),
            Long.class);

        for (DenominationCountInput d : denominations) {
            BigDecimal sub = d.denominationValue().multiply(BigDecimal.valueOf(d.noteCount())).setScale(2, RoundingMode.HALF_UP);
            jdbcTemplate.update("""
                INSERT INTO cash_reconciliation_denominations (reconciliation_id, denomination_value, note_count, subtotal)
                VALUES (:reconId, :denomVal, :noteCount, :subtotal)
                """, new MapSqlParameterSource()
                    .addValue("reconId", reconId)
                    .addValue("denomVal", d.denominationValue())
                    .addValue("noteCount", d.noteCount())
                    .addValue("subtotal", sub));
        }

        return Map.of(
            "id", reconId,
            "expectedClosingCash", expectedClosing,
            "actualCountedCash", actualCounted,
            "reconciliationDifference", difference,
            "cashExcess", difference.compareTo(BigDecimal.ZERO) > 0 ? difference : BigDecimal.ZERO,
            "cashShortage", difference.compareTo(BigDecimal.ZERO) < 0 ? difference.abs() : BigDecimal.ZERO,
            "status", status
        );
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listReconciliations() {
        return jdbcTemplate.queryForList("""
            SELECT id, session_id, expected_amount, counted_amount, variance_amount,
                   status, reason, performed_by, approved_by, approved_at,
                   opening_cash_balance, total_cash_received, total_cash_paid_out,
                   reconciliation_type, created_at
            FROM cash_opening_reconciliations
            ORDER BY created_at DESC
            LIMIT 100
            """, new MapSqlParameterSource());
    }

    @Transactional
    public Map<String, Object> approveReconciliation(Long reconciliationId, Long approverUserId) {
        return jdbcTemplate.queryForMap("""
            UPDATE cash_opening_reconciliations
            SET approved_by = :approverId,
                approved_at = CURRENT_TIMESTAMP
            WHERE id = :id
            RETURNING id, session_id, expected_amount, counted_amount, variance_amount, status, approved_by, approved_at
            """, new MapSqlParameterSource()
                .addValue("id", reconciliationId)
                .addValue("approverId", approverUserId));
    }
}
