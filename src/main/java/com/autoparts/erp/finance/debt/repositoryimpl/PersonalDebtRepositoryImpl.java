package com.autoparts.erp.finance.debt.repositoryimpl;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.CreateDebtRequest;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtSummary;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.UpdateDebtRequest;
import com.autoparts.erp.finance.debt.repository.PersonalDebtRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PersonalDebtRepositoryImpl implements PersonalDebtRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public PersonalDebtRepositoryImpl(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public PageResponse<DebtResponse> listPaged(String status, String search, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("limit", safeSize)
                .addValue("offset", safePage * safeSize);

        StringBuilder where = new StringBuilder("WHERE 1=1");
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status.trim())) {
            where.append(" AND d.status = :status");
            params.addValue("status", status.trim().toUpperCase());
        }
        if (search != null && !search.isBlank()) {
            where.append("""
                     AND (
                        LOWER(d.person_name) LIKE :pattern
                        OR LOWER(d.reference_number) LIKE :pattern
                        OR LOWER(COALESCE(d.phone, '')) LIKE :pattern
                        OR LOWER(COALESCE(d.notes, '')) LIKE :pattern
                     )
                    """);
            params.addValue("pattern", "%" + search.trim().toLowerCase() + "%");
        }

        Long total = jdbc.queryForObject(
                "SELECT COUNT(*) FROM personal_debts d " + where,
                params,
                Long.class
        );
        List<DebtResponse> rows = jdbc.query("""
                SELECT d.*
                FROM personal_debts d
                """ + where + """
                 ORDER BY
                    CASE d.status WHEN 'NOT_RECEIVED' THEN 0 ELSE 1 END ASC,
                    d.given_at DESC,
                    d.id DESC
                LIMIT :limit OFFSET :offset
                """, params, (rs, rowNum) -> mapRow(rs));

        return PageResponse.of(rows, safePage, safeSize, total != null ? total : 0L);
    }

    @Override
    public DebtSummary getSummary() {
        return jdbc.queryForObject("""
                SELECT
                    COUNT(*) FILTER (WHERE status = 'NOT_RECEIVED') AS pending_count,
                    COUNT(*) FILTER (WHERE status = 'RECEIVED') AS received_count,
                    COALESCE(SUM(amount) FILTER (WHERE status = 'NOT_RECEIVED'), 0) AS total_pending_amount,
                    COALESCE(SUM(amount) FILTER (WHERE status = 'RECEIVED'), 0) AS total_received_amount,
                    COALESCE(SUM(amount), 0) AS total_given_amount
                FROM personal_debts
                """, Map.of(), (rs, rowNum) -> new DebtSummary(
                rs.getLong("pending_count"),
                rs.getLong("received_count"),
                rs.getBigDecimal("total_pending_amount"),
                rs.getBigDecimal("total_received_amount"),
                rs.getBigDecimal("total_given_amount")
        ));
    }

    @Override
    public Optional<DebtResponse> findByUuid(UUID uuid) {
        List<DebtResponse> rows = jdbc.query(
                "SELECT * FROM personal_debts WHERE uuid = :uuid",
                Map.of("uuid", uuid),
                (rs, rowNum) -> mapRow(rs)
        );
        return rows.stream().findFirst();
    }

    @Override
    public DebtResponse create(CreateDebtRequest req, Instant givenAt, String fundType, String username) {
        UUID uuid = UUID.randomUUID();
        String refNo = nextReferenceNumber();

        jdbc.update("""
                INSERT INTO personal_debts (
                    uuid, reference_number, person_name, phone, amount, given_at, status, notes, fund_type, created_by
                ) VALUES (
                    :uuid, :refNo, :personName, :phone, :amount, :givenAt, 'NOT_RECEIVED', :notes, :fundType, :username
                )
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("refNo", refNo)
                .addValue("personName", req.personName().trim())
                .addValue("phone", trimOrNull(req.phone()))
                .addValue("amount", req.amount())
                .addValue("givenAt", Timestamp.from(givenAt))
                .addValue("notes", trimOrNull(req.notes()))
                .addValue("fundType", fundType)
                .addValue("username", username));

        return findByUuid(uuid).orElseThrow();
    }

    @Override
    public DebtResponse update(UUID uuid, UpdateDebtRequest req, Instant givenAt, String fundType) {
        jdbc.update("""
                UPDATE personal_debts
                SET person_name = :personName,
                    phone = :phone,
                    amount = :amount,
                    given_at = :givenAt,
                    notes = :notes,
                    fund_type = :fundType,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("personName", req.personName().trim())
                .addValue("phone", trimOrNull(req.phone()))
                .addValue("amount", req.amount())
                .addValue("givenAt", Timestamp.from(givenAt))
                .addValue("notes", trimOrNull(req.notes()))
                .addValue("fundType", fundType));
        return findByUuid(uuid).orElseThrow();
    }

    @Override
    public DebtResponse updateStatus(UUID uuid, String status, Instant receivedAt) {
        jdbc.update("""
                UPDATE personal_debts
                SET status = :status,
                    received_at = :receivedAt,
                    updated_at = CURRENT_TIMESTAMP
                WHERE uuid = :uuid
                """, new MapSqlParameterSource()
                .addValue("uuid", uuid)
                .addValue("status", status)
                .addValue("receivedAt", receivedAt != null ? Timestamp.from(receivedAt) : null));
        return findByUuid(uuid).orElseThrow();
    }

    @Override
    public int delete(UUID uuid) {
        return jdbc.update(
                "DELETE FROM personal_debts WHERE uuid = :uuid",
                Map.of("uuid", uuid)
        );
    }

    private String nextReferenceNumber() {
        int year = LocalDate.now().getYear();
        String prefix = "DBT-" + year + "-";
        Long maxSeq = jdbc.queryForObject("""
                SELECT COALESCE(MAX(CAST(SPLIT_PART(reference_number, '-', 3) AS BIGINT)), 0)
                FROM personal_debts
                WHERE reference_number LIKE :prefix
                """, Map.of("prefix", prefix + "%"), Long.class);
        return String.format("%s%04d", prefix, (maxSeq != null ? maxSeq : 0L) + 1);
    }

    private static DebtResponse mapRow(ResultSet rs) throws SQLException {
        return new DebtResponse(
                rs.getObject("uuid", UUID.class),
                rs.getString("reference_number"),
                rs.getString("person_name"),
                rs.getString("phone"),
                rs.getBigDecimal("amount"),
                toInstant(rs.getTimestamp("given_at")),
                rs.getString("status"),
                toInstant(rs.getTimestamp("received_at")),
                rs.getString("notes"),
                rs.getString("fund_type"),
                rs.getString("created_by"),
                toInstant(rs.getTimestamp("created_at")),
                toInstant(rs.getTimestamp("updated_at"))
        );
    }

    private static String trimOrNull(String v) {
        if (v == null) return null;
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }
}
