package com.autoparts.erp.cashregister.repositoryimpl;

import com.autoparts.erp.cashregister.dto.CashOpeningReconciliationResponse;
import com.autoparts.erp.cashregister.dto.CashReconciliationSettingsDto;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.repository.CashOpeningReconciliationRepository;
import com.autoparts.erp.common.dto.PageResponse;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class CashOpeningReconciliationRepositoryImpl implements CashOpeningReconciliationRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public CashOpeningReconciliationRepositoryImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private static final RowMapper<CashReconciliationSettingsDto> SETTINGS_MAPPER = (rs, rowNum) ->
            new CashReconciliationSettingsDto(
                    rs.getBigDecimal("opening_variance_tolerance"),
                    rs.getBoolean("require_approval_above_tolerance"),
                    toInstant(rs.getTimestamp("updated_at")),
                    rs.getString("updated_by")
            );

    private static final RowMapper<ClosedSessionSummary> CLOSED_SESSION_MAPPER = (rs, rowNum) -> {
        Timestamp ts = rs.getTimestamp("closed_at");
        return new ClosedSessionSummary(
                rs.getLong("id"),
                rs.getObject("uuid", UUID.class),
                ts == null ? null : ts.toInstant().atOffset(ZoneOffset.UTC),
                rs.getBigDecimal("actual_closing_balance")
        );
    };

    private static final RowMapper<ReconciliationRow> ROW_MAPPER = (rs, rowNum) -> new ReconciliationRow(
            rs.getLong("id"),
            rs.getObject("uuid", UUID.class),
            rs.getLong("cash_register_id"),
            rs.getObject("register_uuid", UUID.class),
            rs.getString("register_name"),
            FundType.valueOf(rs.getString("fund_type")),
            rs.getObject("business_date", LocalDate.class),
            rs.getObject("previous_session_id", Long.class),
            rs.getObject("previous_session_uuid", UUID.class),
            rs.getObject("opened_session_id", Long.class),
            rs.getObject("opened_session_uuid", UUID.class),
            rs.getBigDecimal("expected_opening_balance"),
            rs.getBigDecimal("actual_opening_balance"),
            rs.getBigDecimal("difference_amount"),
            rs.getString("variance_type"),
            rs.getString("reason_code"),
            rs.getString("explanation"),
            rs.getString("approval_status"),
            rs.getBigDecimal("tolerance_applied"),
            rs.getString("opening_notes"),
            rs.getLong("submitted_by"),
            rs.getString("submitted_by_username"),
            toInstant(rs.getTimestamp("submitted_at")),
            rs.getObject("reviewed_by", Long.class),
            rs.getString("reviewed_by_username"),
            toInstant(rs.getTimestamp("reviewed_at")),
            rs.getString("rejection_reason"),
            rs.getObject("linked_expense_uuid", UUID.class),
            rs.getObject("linked_movement_uuid", UUID.class)
    );

    private static final String BASE_SELECT = """
            SELECT r.*,
                   cr.uuid AS register_uuid,
                   cr.name AS register_name,
                   prev.uuid AS previous_session_uuid,
                   opened.uuid AS opened_session_uuid
            FROM cash_opening_reconciliations r
            JOIN cash_registers cr ON cr.id = r.cash_register_id
            LEFT JOIN cash_register_sessions prev ON prev.id = r.previous_session_id
            LEFT JOIN cash_register_sessions opened ON opened.id = r.opened_session_id
            """;

    @Override
    public CashReconciliationSettingsDto getSettings() {
        return jdbcTemplate.query(
                "SELECT * FROM cash_reconciliation_settings WHERE id = 1",
                new MapSqlParameterSource(),
                SETTINGS_MAPPER
        ).stream().findFirst().orElse(new CashReconciliationSettingsDto(BigDecimal.ZERO, true, null, null));
    }

    @Override
    public CashReconciliationSettingsDto updateSettings(BigDecimal tolerance, boolean requireApprovalAboveTolerance, String username) {
        String sql = """
                UPDATE cash_reconciliation_settings
                SET opening_variance_tolerance = :tolerance,
                    require_approval_above_tolerance = :requireApproval,
                    updated_at = CURRENT_TIMESTAMP,
                    updated_by = :username
                WHERE id = 1
                RETURNING *
                """;
        return jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("tolerance", tolerance)
                .addValue("requireApproval", requireApprovalAboveTolerance)
                .addValue("username", username), SETTINGS_MAPPER);
    }

    @Override
    public Optional<ClosedSessionSummary> findLatestClosedSession(Long registerId, FundType fundType, OffsetDateTime beforeInstant) {
        String sql = """
                SELECT id, uuid, closed_at, actual_closing_balance
                FROM cash_register_sessions
                WHERE cash_register_id = :registerId
                  AND fund_type = :fundType
                  AND status = 'CLOSED'
                  AND actual_closing_balance IS NOT NULL
                  AND (CAST(:beforeInstant AS TIMESTAMPTZ) IS NULL OR closed_at < :beforeInstant)
                ORDER BY closed_at DESC, id DESC
                LIMIT 1
                """;
        return jdbcTemplate.query(sql, new MapSqlParameterSource()
                .addValue("registerId", registerId)
                .addValue("fundType", fundType.name())
                .addValue("beforeInstant", beforeInstant == null ? null : Timestamp.from(beforeInstant.toInstant())), CLOSED_SESSION_MAPPER)
                .stream().findFirst();
    }

    @Override
    public Optional<ReconciliationRow> findPendingForRegisterFundDate(Long registerId, FundType fundType, LocalDate businessDate) {
        String sql = BASE_SELECT + """
                WHERE r.cash_register_id = :registerId
                  AND r.fund_type = :fundType
                  AND r.business_date = :businessDate
                  AND r.approval_status = 'PENDING_APPROVAL'
                ORDER BY r.submitted_at DESC, r.id DESC
                LIMIT 1
                """;
        return jdbcTemplate.query(sql, new MapSqlParameterSource()
                .addValue("registerId", registerId)
                .addValue("fundType", fundType.name())
                .addValue("businessDate", businessDate), ROW_MAPPER).stream().findFirst();
    }

    @Override
    public Optional<ReconciliationRow> findLatestForRegisterFundDate(Long registerId, FundType fundType, LocalDate businessDate) {
        String sql = BASE_SELECT + """
                WHERE r.cash_register_id = :registerId
                  AND r.fund_type = :fundType
                  AND r.business_date = :businessDate
                ORDER BY r.submitted_at DESC, r.id DESC
                LIMIT 1
                """;
        return jdbcTemplate.query(sql, new MapSqlParameterSource()
                .addValue("registerId", registerId)
                .addValue("fundType", fundType.name())
                .addValue("businessDate", businessDate), ROW_MAPPER).stream().findFirst();
    }

    @Override
    public Optional<ReconciliationRow> findByUuid(UUID uuid) {
        return jdbcTemplate.query(
                BASE_SELECT + " WHERE r.uuid = :uuid",
                new MapSqlParameterSource("uuid", uuid),
                ROW_MAPPER
        ).stream().findFirst();
    }

    @Override
    public ReconciliationRow create(
            Long cashRegisterId,
            FundType fundType,
            LocalDate businessDate,
            Long previousSessionId,
            Long openedSessionId,
            BigDecimal expectedOpeningBalance,
            BigDecimal actualOpeningBalance,
            BigDecimal differenceAmount,
            String varianceType,
            String reasonCode,
            String explanation,
            String approvalStatus,
            BigDecimal toleranceApplied,
            String openingNotes,
            Long submittedBy,
            String submittedByUsername,
            UUID linkedExpenseUuid,
            UUID linkedMovementUuid
    ) {
        String sql = """
                INSERT INTO cash_opening_reconciliations (
                    cash_register_id, fund_type, business_date, previous_session_id, opened_session_id,
                    expected_opening_balance, actual_opening_balance, difference_amount, variance_type,
                    reason_code, explanation, approval_status, tolerance_applied, opening_notes,
                    submitted_by, submitted_by_username, linked_expense_uuid, linked_movement_uuid
                ) VALUES (
                    :registerId, :fundType, :businessDate, :previousSessionId, :openedSessionId,
                    :expectedOpening, :actualOpening, :difference, :varianceType,
                    :reasonCode, :explanation, :approvalStatus, :toleranceApplied, :openingNotes,
                    :submittedBy, :submittedByUsername, :linkedExpenseUuid, :linkedMovementUuid
                )
                RETURNING uuid
                """;
        UUID uuid = jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("registerId", cashRegisterId)
                .addValue("fundType", fundType.name())
                .addValue("businessDate", businessDate)
                .addValue("previousSessionId", previousSessionId)
                .addValue("openedSessionId", openedSessionId)
                .addValue("expectedOpening", expectedOpeningBalance)
                .addValue("actualOpening", actualOpeningBalance)
                .addValue("difference", differenceAmount)
                .addValue("varianceType", varianceType)
                .addValue("reasonCode", reasonCode)
                .addValue("explanation", explanation)
                .addValue("approvalStatus", approvalStatus)
                .addValue("toleranceApplied", toleranceApplied)
                .addValue("openingNotes", openingNotes)
                .addValue("submittedBy", submittedBy)
                .addValue("submittedByUsername", submittedByUsername)
                .addValue("linkedExpenseUuid", linkedExpenseUuid)
                .addValue("linkedMovementUuid", linkedMovementUuid), UUID.class);
        return findByUuid(uuid).orElseThrow();
    }

    @Override
    public ReconciliationRow markApproved(Long id, Long openedSessionId, Long reviewerId, String reviewerUsername) {
        String sql = """
                UPDATE cash_opening_reconciliations
                SET approval_status = 'APPROVED',
                    opened_session_id = :openedSessionId,
                    reviewed_by = :reviewerId,
                    reviewed_by_username = :reviewerUsername,
                    reviewed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                RETURNING uuid
                """;
        UUID uuid = jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("openedSessionId", openedSessionId)
                .addValue("reviewerId", reviewerId)
                .addValue("reviewerUsername", reviewerUsername), UUID.class);
        return findByUuid(uuid).orElseThrow();
    }

    @Override
    public ReconciliationRow markRejected(Long id, Long reviewerId, String reviewerUsername, String rejectionReason) {
        String sql = """
                UPDATE cash_opening_reconciliations
                SET approval_status = 'REJECTED',
                    reviewed_by = :reviewerId,
                    reviewed_by_username = :reviewerUsername,
                    reviewed_at = CURRENT_TIMESTAMP,
                    rejection_reason = :rejectionReason,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id
                RETURNING uuid
                """;
        UUID uuid = jdbcTemplate.queryForObject(sql, new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("reviewerId", reviewerId)
                .addValue("reviewerUsername", reviewerUsername)
                .addValue("rejectionReason", rejectionReason), UUID.class);
        return findByUuid(uuid).orElseThrow();
    }

    @Override
    public PageResponse<CashOpeningReconciliationResponse> findPaged(String status, String fundType, int page, int size) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("status", status)
                .addValue("fundType", fundType)
                .addValue("limit", size)
                .addValue("offset", (long) page * size);

        String where = """
                WHERE (CAST(:status AS VARCHAR) IS NULL OR r.approval_status = :status)
                  AND (CAST(:fundType AS VARCHAR) IS NULL OR r.fund_type = :fundType)
                """;

        Long total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cash_opening_reconciliations r " + where, params, Long.class);
        long totalElements = total == null ? 0L : total;

        List<CashOpeningReconciliationResponse> content = jdbcTemplate.query(
                BASE_SELECT + where + " ORDER BY r.submitted_at DESC, r.id DESC LIMIT :limit OFFSET :offset",
                params,
                ROW_MAPPER
        ).stream().map(CashOpeningReconciliationRepositoryImpl::toResponse).toList();

        int totalPages = size == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(content, page, size, totalElements, totalPages, page == 0, page + 1 >= totalPages);
    }

    public static CashOpeningReconciliationResponse toResponse(ReconciliationRow row) {
        return new CashOpeningReconciliationResponse(
                row.uuid(),
                row.registerUuid(),
                row.registerName(),
                row.fundType(),
                row.businessDate(),
                row.previousSessionUuid(),
                row.openedSessionUuid(),
                row.expectedOpeningBalance(),
                row.actualOpeningBalance(),
                row.differenceAmount(),
                row.varianceType(),
                row.reasonCode(),
                row.explanation(),
                row.approvalStatus(),
                row.toleranceApplied(),
                row.openingNotes(),
                row.submittedByUsername(),
                row.submittedAt(),
                row.reviewedByUsername(),
                row.reviewedAt(),
                row.rejectionReason(),
                row.linkedExpenseUuid(),
                row.linkedMovementUuid()
        );
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
