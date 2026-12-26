package com.autoparts.erp.cashregister.repositoryimpl;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;
import com.autoparts.erp.cashregister.enums.CashSessionStatus;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.model.CashRegister;
import com.autoparts.erp.cashregister.model.CashRegisterMovement;
import com.autoparts.erp.cashregister.model.CashRegisterSession;
import com.autoparts.erp.cashregister.repository.CashRegisterRepository;

@Repository
public class CashRegisterRepositoryImpl implements CashRegisterRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public CashRegisterRepositoryImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<CashRegister> registerMapper = (rs, rowNum) ->
        new CashRegister(
            rs.getLong("id"),
            rs.getObject("uuid", UUID.class),
            rs.getString("register_code"),
            rs.getString("name"),
            rs.getString("description"),
            rs.getBoolean("active"),
            rs.getObject("created_at", OffsetDateTime.class),
            rs.getObject("updated_at", OffsetDateTime.class)
        );

    private final RowMapper<CashRegisterSession> sessionMapper =
        (rs, rowNum) -> new CashRegisterSession(
            rs.getLong("id"),
            rs.getObject("uuid", UUID.class),
            rs.getLong("cash_register_id"),
            rs.getString("register_name"),
            FundType.valueOf(rs.getString("fund_type")),
            rs.getLong("opened_by"),
            rs.getString("opened_by_username"),
            rs.getObject("opened_at", OffsetDateTime.class),
            rs.getBigDecimal("opening_balance"),
            rs.getString("opening_notes"),
            rs.getObject("closed_by", Long.class),
            rs.getString("closed_by_username"),
            rs.getObject("closed_at", OffsetDateTime.class),
            rs.getBigDecimal("expected_closing_balance"),
            rs.getBigDecimal("actual_closing_balance"),
            rs.getBigDecimal("difference_amount"),
            rs.getString("difference_reason"),
            CashSessionStatus.valueOf(rs.getString("status"))
        );

    private final RowMapper<CashRegisterMovement> movementMapper =
        (rs, rowNum) -> new CashRegisterMovement(
            rs.getLong("id"),
            rs.getObject("uuid", UUID.class),
            rs.getLong("session_id"),
            FundType.valueOf(rs.getString("fund_type")),
            CashMovementType.valueOf(rs.getString("movement_type")),
            CashMovementSourceType.valueOf(rs.getString("source_type")),
            rs.getObject("source_uuid", UUID.class),
            rs.getObject("transfer_reference", UUID.class),
            rs.getString("reference_number"),
            rs.getBigDecimal("amount"),
            rs.getString("description"),
            rs.getLong("created_by"),
            rs.getObject("created_at", OffsetDateTime.class)
        );

    @Override
    public void lockRegisterSetup() {
        // Serialize initial register setup across concurrent requests.
        jdbcTemplate.getJdbcTemplate().execute("SELECT pg_advisory_xact_lock(781234, 1)");
    }

    @Override
    public long countActiveRegisters() {
        Long count = jdbcTemplate.getJdbcTemplate().queryForObject(
            "SELECT COUNT(*) FROM cash_registers WHERE active = TRUE", Long.class);
        return count == null ? 0L : count;
    }

    @Override
    public CashRegister createRegister(CashRegister register) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("uuid", register.uuid())
                .addValue("registerCode", register.registerCode())
                .addValue("name", register.name())
                .addValue("description", register.description());

        return jdbcTemplate.queryForObject(
            """
            INSERT INTO cash_registers (
                uuid, register_code, name, description
            )
            VALUES (:uuid, :registerCode, :name, :description)
            RETURNING *
            """,
            params,
            registerMapper
        );
    }

    @Override
    public Optional<CashRegister> findRegisterByUuid(UUID uuid) {
        MapSqlParameterSource params = new MapSqlParameterSource("uuid", uuid);

        return jdbcTemplate.query(
            """
            SELECT *
            FROM cash_registers
            WHERE uuid = :uuid
            """,
            params,
            registerMapper
        ).stream().findFirst();
    }

    @Override
    public List<CashRegister> findAllRegisters() {

        return jdbcTemplate.query(
            """
            SELECT *
            FROM cash_registers
            ORDER BY created_at DESC, id DESC
            LIMIT 50
            """,
            new MapSqlParameterSource(),
            registerMapper
        );
    }

    private static final String SESSION_SELECT = """
        SELECT
            s.*,
            r.name AS register_name,
            ou.username AS opened_by_username,
            cu.username AS closed_by_username
        FROM cash_register_sessions s
        JOIN cash_registers r
            ON r.id = s.cash_register_id
        LEFT JOIN users ou
            ON ou.id = s.opened_by
        LEFT JOIN users cu
            ON cu.id = s.closed_by
        """;

    @Override
    public Optional<CashRegisterSession> findOpenSessionForUpdate(
        UUID registerUuid,
        FundType fundType
    ) {
        FundType resolvedFund = fundType != null ? fundType : FundType.PETTY_CASH;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("registerUuid", registerUuid)
                .addValue("fundType", resolvedFund.name());

        return jdbcTemplate.query(
            SESSION_SELECT + """
                WHERE r.uuid = :registerUuid
                  AND s.fund_type = :fundType
                  AND s.status = 'OPEN'
                FOR UPDATE OF s
                """,
            params,
            sessionMapper
        ).stream().findFirst();
    }

    @Override
    public CashRegisterSession openSession(
        UUID sessionUuid,
        Long registerId,
        Long userId,
        BigDecimal openingBalance,
        FundType fundType
    ) {
        FundType resolvedFund = fundType != null ? fundType : FundType.PETTY_CASH;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("sessionUuid", sessionUuid)
                .addValue("registerId", registerId)
                .addValue("userId", userId)
                .addValue("openingBalance", openingBalance)
                .addValue("fundType", resolvedFund.name());

        return jdbcTemplate.queryForObject(
            """
            INSERT INTO cash_register_sessions (
                uuid,
                cash_register_id,
                fund_type,
                opened_by,
                opening_balance
            )
            VALUES (:sessionUuid, :registerId, :fundType, :userId, :openingBalance)
            RETURNING
                id, uuid, cash_register_id, fund_type, opened_by,
                opened_at, opening_balance, opening_notes, closed_by,
                closed_at, expected_closing_balance,
                actual_closing_balance, difference_amount, difference_reason, status,
                (SELECT name FROM cash_registers WHERE id = cash_register_id) AS register_name,
                (SELECT username FROM users WHERE id = opened_by) AS opened_by_username,
                NULL::VARCHAR AS closed_by_username
            """,
            params,
            sessionMapper
        );
    }

    @Override
    public Optional<CashRegisterSession> findSessionByUuid(UUID uuid) {
        MapSqlParameterSource params = new MapSqlParameterSource("uuid", uuid);

        return jdbcTemplate.query(
            SESSION_SELECT + " WHERE s.uuid = :uuid",
            params,
            sessionMapper
        ).stream().findFirst();
    }

    @Override
    public Optional<CashRegisterSession> findSessionByUuidForUpdate(
        UUID uuid
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource("uuid", uuid);

        return jdbcTemplate.query(
            SESSION_SELECT + """
                WHERE s.uuid = :uuid
                FOR UPDATE OF s
                """,
            params,
            sessionMapper
        ).stream().findFirst();
    }

    @Override
    public boolean closeSession(
        Long sessionId,
        Long userId,
        BigDecimal expectedBalance,
        BigDecimal actualBalance,
        BigDecimal differenceAmount
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("expectedBalance", expectedBalance)
                .addValue("actualBalance", actualBalance)
                .addValue("differenceAmount", differenceAmount)
                .addValue("sessionId", sessionId);

        return jdbcTemplate.update(
            """
            UPDATE cash_register_sessions
            SET status = 'CLOSED',
                closed_by = :userId,
                closed_at = CURRENT_TIMESTAMP,
                expected_closing_balance = :expectedBalance,
                actual_closing_balance = :actualBalance,
                difference_amount = :differenceAmount
            WHERE id = :sessionId
              AND status = 'OPEN'
            """,
            params
        ) == 1;
    }

    @Override
    public CashRegisterMovement createMovement(
        CashRegisterMovement movement
    ) {
        FundType resolvedFund = movement.fundType() != null ? movement.fundType() : FundType.PETTY_CASH;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("uuid", movement.uuid())
                .addValue("sessionId", movement.sessionId())
                .addValue("fundType", resolvedFund.name())
                .addValue("movementType", movement.movementType().name())
                .addValue("sourceType", movement.sourceType().name())
                .addValue("sourceUuid", movement.sourceUuid())
                .addValue("transferReference", movement.transferReference())
                .addValue("referenceNumber", movement.referenceNumber())
                .addValue("amount", movement.amount())
                .addValue("description", movement.description())
                .addValue("createdBy", movement.createdBy());

        return jdbcTemplate.queryForObject(
            """
            INSERT INTO cash_register_movements (
                uuid,
                session_id,
                fund_type,
                movement_type,
                source_type,
                source_uuid,
                transfer_reference,
                reference_number,
                amount,
                description,
                created_by
            )
            VALUES (
                :uuid, :sessionId, :fundType, :movementType, :sourceType,
                :sourceUuid, :transferReference, :referenceNumber,
                :amount, :description, :createdBy
            )
            RETURNING *
            """,
            params,
            movementMapper
        );
    }

    @Override
    public boolean existsMovementForDirection(String sourceType, UUID sourceUuid, String movementType) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("sourceType", sourceType)
                .addValue("sourceUuid", sourceUuid)
                .addValue("movementType", movementType);

        Boolean exists = jdbcTemplate.queryForObject(
            """
            SELECT EXISTS (
                SELECT 1
                FROM cash_register_movements
                WHERE source_type = :sourceType
                  AND source_uuid = :sourceUuid
                  AND movement_type = :movementType
            )
            """,
            params,
            Boolean.class
        );

        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean existsMovement(String sourceType, UUID sourceUuid) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("sourceType", sourceType)
                .addValue("sourceUuid", sourceUuid);

        Boolean exists = jdbcTemplate.queryForObject(
            """
            SELECT EXISTS (
                SELECT 1
                FROM cash_register_movements
                WHERE source_type = :sourceType
                  AND source_uuid = :sourceUuid
            )
            """,
            params,
            Boolean.class
        );

        return Boolean.TRUE.equals(exists);
    }

    private static final Map<String, String> CASH_MOVEMENT_SORT_ALLOWLIST = Map.of(
            "id", "id",
            "createdAt", "created_at",
            "amount", "amount",
            "movementType", "movement_type"
    );

    @Override
    public List<CashRegisterMovement> findMovements(Long sessionId) {
        MapSqlParameterSource params = new MapSqlParameterSource("sessionId", sessionId);

        return jdbcTemplate.query(
            """
            SELECT *
            FROM cash_register_movements
            WHERE session_id = :sessionId
            ORDER BY created_at, id
            LIMIT 501
            """,
            params,
            movementMapper
        );
    }

    @Override
    public List<CashRegisterMovement> findMovementsPaged(
            Long sessionId,
            int offset,
            int limit,
            String sortBy,
            String sortDir
    ) {
        return findMovementsPaged(sessionId, null, null, offset, limit, sortBy, sortDir);
    }

    @Override
    public List<CashRegisterMovement> findMovementsPaged(
            Long sessionId,
            LocalDate fromDate,
            LocalDate toDate,
            int offset,
            int limit,
            String sortBy,
            String sortDir
    ) {
        StringBuilder sql = new StringBuilder("""
            SELECT *
            FROM cash_register_movements
            WHERE session_id = :sessionId
            """);
        MapSqlParameterSource params = new MapSqlParameterSource("sessionId", sessionId);
        if (fromDate != null) {
            sql.append(" AND COALESCE(transaction_date, created_at::date) >= :fromDate");
            params.addValue("fromDate", fromDate);
        }
        if (toDate != null) {
            sql.append(" AND COALESCE(transaction_date, created_at::date) <= :toDate");
            params.addValue("toDate", toDate);
        }

        String sortColumn = CASH_MOVEMENT_SORT_ALLOWLIST.getOrDefault(sortBy, "created_at");
        String direction = "ASC".equalsIgnoreCase(sortDir) ? "ASC" : "DESC";
        sql.append(" ORDER BY ").append(sortColumn).append(" ").append(direction);
        if (!"id".equals(sortColumn)) {
            sql.append(", id DESC");
        }
        sql.append(" LIMIT :limit OFFSET :offset");

        params.addValue("limit", Math.max(1, Math.min(limit, 100)));
        params.addValue("offset", Math.max(0, offset));

        return jdbcTemplate.query(sql.toString(), params, movementMapper);
    }

    @Override
    public long countMovements(Long sessionId) {
        return countMovements(sessionId, null, null);
    }

    @Override
    public long countMovements(Long sessionId, LocalDate fromDate, LocalDate toDate) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM cash_register_movements WHERE session_id = :sessionId");
        MapSqlParameterSource params = new MapSqlParameterSource("sessionId", sessionId);
        if (fromDate != null) {
            sql.append(" AND COALESCE(transaction_date, created_at::date) >= :fromDate");
            params.addValue("fromDate", fromDate);
        }
        if (toDate != null) {
            sql.append(" AND COALESCE(transaction_date, created_at::date) <= :toDate");
            params.addValue("toDate", toDate);
        }
        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count != null ? count : 0L;
    }

    @Override
    public List<CashRegisterMovement> findAllMovementsPaged(
            Long sessionId,
            FundType fundType,
            LocalDate fromDate,
            LocalDate toDate,
            String movementType,
            Long categoryId,
            String referenceNumber,
            String reversalStatus,
            int offset,
            int limit,
            String sortBy,
            String sortDir
    ) {
        StringBuilder sql = new StringBuilder("SELECT * FROM cash_register_movements m WHERE 1=1 ");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendAllMovementFilters(sql, params, sessionId, fundType, fromDate, toDate, movementType, categoryId, referenceNumber, reversalStatus);

        String sortColumn = switch (sortBy != null ? sortBy : "createdAt") {
            case "id" -> "m.id";
            case "amount" -> "m.amount";
            case "movementType" -> "m.movement_type";
            case "transactionDate" -> "m.transaction_date";
            default -> "m.created_at";
        };
        String direction = "ASC".equalsIgnoreCase(sortDir) ? "ASC" : "DESC";
        sql.append(" ORDER BY ").append(sortColumn).append(" ").append(direction);
        if (!"m.id".equals(sortColumn)) {
            sql.append(", m.id DESC");
        }
        sql.append(" LIMIT :limit OFFSET :offset");
        params.addValue("limit", Math.max(1, Math.min(limit, 100)));
        params.addValue("offset", Math.max(0, offset));

        return jdbcTemplate.query(sql.toString(), params, movementMapper);
    }

    @Override
    public long countAllMovements(
            Long sessionId,
            FundType fundType,
            LocalDate fromDate,
            LocalDate toDate,
            String movementType,
            Long categoryId,
            String referenceNumber,
            String reversalStatus
    ) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM cash_register_movements m WHERE 1=1 ");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendAllMovementFilters(sql, params, sessionId, fundType, fromDate, toDate, movementType, categoryId, referenceNumber, reversalStatus);
        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count != null ? count : 0L;
    }

    private void appendAllMovementFilters(
            StringBuilder sql,
            MapSqlParameterSource params,
            Long sessionId,
            FundType fundType,
            LocalDate fromDate,
            LocalDate toDate,
            String movementType,
            Long categoryId,
            String referenceNumber,
            String reversalStatus
    ) {
        if (sessionId != null) {
            sql.append(" AND m.session_id = :sessionId");
            params.addValue("sessionId", sessionId);
        }
        if (fundType != null) {
            sql.append(" AND m.fund_type = :fundType");
            params.addValue("fundType", fundType.name());
        }
        if (fromDate != null) {
            sql.append(" AND COALESCE(m.transaction_date, m.created_at::date) >= :fromDate");
            params.addValue("fromDate", fromDate);
        }
        if (toDate != null) {
            sql.append(" AND COALESCE(m.transaction_date, m.created_at::date) <= :toDate");
            params.addValue("toDate", toDate);
        }
        if (movementType != null && !movementType.isBlank()) {
            sql.append(" AND m.movement_type = :movementType");
            params.addValue("movementType", movementType.trim().toUpperCase());
        }
        if (categoryId != null) {
            sql.append(" AND m.category_id = :categoryId");
            params.addValue("categoryId", categoryId);
        }
        if (referenceNumber != null && !referenceNumber.isBlank()) {
            sql.append(" AND LOWER(COALESCE(m.reference_number, '')) LIKE LOWER(:refLike)");
            params.addValue("refLike", "%" + referenceNumber.trim() + "%");
        }
        if (reversalStatus != null && !reversalStatus.isBlank()) {
            switch (reversalStatus.trim().toUpperCase()) {
                case "ACTIVE" -> sql.append(" AND m.reversed_at IS NULL AND m.reversal_of_id IS NULL");
                case "REVERSED" -> sql.append(" AND m.reversed_at IS NOT NULL");
                case "REVERSAL" -> sql.append(" AND m.reversal_of_id IS NOT NULL");
                default -> { }
            }
        }
    }

    @Override
    public BigDecimal calculateTotalByType(
        Long sessionId,
        String movementType
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("sessionId", sessionId)
                .addValue("movementType", movementType);

        return jdbcTemplate.queryForObject(
            """
            SELECT COALESCE(SUM(amount), 0)
            FROM cash_register_movements
            WHERE session_id = :sessionId
              AND movement_type = :movementType
            """,
            params,
            BigDecimal.class
        );
    }

    @Override
    public Optional<CashRegisterSession> findLatestSession(
        UUID registerUuid
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource("registerUuid", registerUuid);

        return jdbcTemplate.query(
            SESSION_SELECT + """
                WHERE r.uuid = :registerUuid
                ORDER BY s.opened_at DESC
                LIMIT 1
                """,
            params,
            sessionMapper
        ).stream().findFirst();
    }

    @Override
    public Optional<CashRegisterSession> findLatestSession(
        UUID registerUuid,
        FundType fundType
    ) {
        FundType resolvedFund = fundType != null ? fundType : FundType.PETTY_CASH;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("registerUuid", registerUuid)
                .addValue("fundType", resolvedFund.name());

        return jdbcTemplate.query(
            SESSION_SELECT + """
                WHERE r.uuid = :registerUuid
                  AND s.fund_type = :fundType
                ORDER BY s.opened_at DESC
                LIMIT 1
                """,
            params,
            sessionMapper
        ).stream().findFirst();
    }

    @Override
    public Optional<CashRegisterSession> findOpenSessionForUserUpdate(
        Long userId,
        FundType fundType
    ) {
        FundType resolvedFund = fundType != null ? fundType : FundType.PETTY_CASH;
        String sql = SESSION_SELECT + """
            WHERE s.opened_by = :userId
              AND s.fund_type = :fundType
              AND s.status = 'OPEN'
            ORDER BY s.opened_at DESC
            LIMIT 1
            FOR UPDATE OF s
            """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("fundType", resolvedFund.name());

        return jdbcTemplate.query(sql, params, sessionMapper).stream().findFirst();
    }

    @Override
    public Optional<CashRegisterSession> findOpenSessionByFundTypeForUpdate(FundType fundType) {
        FundType resolvedFund = fundType != null ? fundType : FundType.PETTY_CASH;
        String sql = SESSION_SELECT + """
            WHERE s.fund_type = :fundType
              AND s.status = 'OPEN'
            ORDER BY s.opened_at DESC
            LIMIT 1
            FOR UPDATE OF s
            """;

        return jdbcTemplate.query(
            sql,
            new MapSqlParameterSource("fundType", resolvedFund.name()),
            sessionMapper
        ).stream().findFirst();
    }

    @Override
    public List<CashRegisterSession> findAllOpenSessions() {
        return jdbcTemplate.query(
            SESSION_SELECT + """
                WHERE s.status = 'OPEN'
                ORDER BY s.fund_type ASC, s.opened_at DESC
                """,
            new MapSqlParameterSource(),
            sessionMapper
        );
    }
    
    @Override
    public Optional<CashRegisterMovement> findMovementBySource(
        String sourceType,
        UUID sourceUuid
    ) {

        String sql = """
            SELECT *
            FROM cash_register_movements
            WHERE source_type = :sourceType
              AND source_uuid = :sourceUuid
            LIMIT 1
            """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("sourceType", sourceType)
                .addValue("sourceUuid", sourceUuid);

        return jdbcTemplate.query(sql, params, movementMapper).stream().findFirst();
    }

    @Override
    public void updateSessionOpeningNotes(Long sessionId, String openingNotes) {
        jdbcTemplate.update(
            "UPDATE cash_register_sessions SET opening_notes = :openingNotes WHERE id = :sessionId",
            new MapSqlParameterSource().addValue("openingNotes", openingNotes).addValue("sessionId", sessionId)
        );
    }

    @Override
    public void updateSessionClosingMetadata(
            Long sessionId,
            int d500, int d200, int d100, int d50, int d20, int d10,
            BigDecimal coinsAmount,
            boolean denominationsUsed,
            String differenceReason
    ) {
        jdbcTemplate.update(
            """
            UPDATE cash_register_sessions
            SET denomination_500 = :d500,
                denomination_200 = :d200,
                denomination_100 = :d100,
                denomination_50 = :d50,
                denomination_20 = :d20,
                denomination_10 = :d10,
                coins_amount = :coinsAmount,
                denominations_used = :denominationsUsed,
                difference_reason = :differenceReason
            WHERE id = :sessionId
            """,
            new MapSqlParameterSource()
                .addValue("sessionId", sessionId)
                .addValue("d500", d500)
                .addValue("d200", d200)
                .addValue("d100", d100)
                .addValue("d50", d50)
                .addValue("d20", d20)
                .addValue("d10", d10)
                .addValue("coinsAmount", coinsAmount != null ? coinsAmount : BigDecimal.ZERO)
                .addValue("denominationsUsed", denominationsUsed)
                .addValue("differenceReason", differenceReason)
        );
    }

    @Override
    public List<CashRegisterSession> findSessionsPaged(
            UUID registerUuid,
            FundType fundType,
            String status,
            LocalDate fromDate,
            LocalDate toDate,
            int offset,
            int limit
    ) {
        StringBuilder sql = new StringBuilder(SESSION_SELECT).append(" WHERE 1=1 ");
        MapSqlParameterSource params = new MapSqlParameterSource();
        applySessionFilters(sql, params, registerUuid, fundType, status, fromDate, toDate);
        sql.append(" ORDER BY s.opened_at DESC, s.id DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", Math.max(1, Math.min(limit, 100)));
        params.addValue("offset", Math.max(0, offset));
        return jdbcTemplate.query(sql.toString(), params, sessionMapper);
    }

    @Override
    public long countSessionsPaged(
            UUID registerUuid,
            FundType fundType,
            String status,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        StringBuilder sql = new StringBuilder("""
            SELECT COUNT(*)
            FROM cash_register_sessions s
            JOIN cash_registers r ON r.id = s.cash_register_id
            WHERE 1=1
            """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        applySessionFilters(sql, params, registerUuid, fundType, status, fromDate, toDate);
        Long count = jdbcTemplate.queryForObject(sql.toString(), params, Long.class);
        return count != null ? count : 0L;
    }

    private void applySessionFilters(
            StringBuilder sql,
            MapSqlParameterSource params,
            UUID registerUuid,
            FundType fundType,
            String status,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        if (registerUuid != null) {
            sql.append(" AND r.uuid = :registerUuid");
            params.addValue("registerUuid", registerUuid);
        }
        if (fundType != null) {
            sql.append(" AND s.fund_type = :fundType");
            params.addValue("fundType", fundType.name());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND s.status = :status");
            params.addValue("status", status.trim().toUpperCase());
        }
        if (fromDate != null) {
            sql.append(" AND s.opened_at >= CAST(:fromDate AS DATE)");
            params.addValue("fromDate", fromDate);
        }
        if (toDate != null) {
            sql.append(" AND s.opened_at < CAST(:toDate AS DATE) + INTERVAL '1 day'");
            params.addValue("toDate", toDate);
        }
    }

    @Override
    public Optional<CashRegisterSession> findOpenSessionForUser(Long userId) {
        return jdbcTemplate.query(
            SESSION_SELECT + """
                WHERE s.opened_by = :userId
                  AND s.status = 'OPEN'
                ORDER BY s.opened_at DESC
                LIMIT 1
                """,
            new MapSqlParameterSource("userId", userId),
            sessionMapper
        ).stream().findFirst();
    }
}
