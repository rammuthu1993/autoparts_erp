package com.autoparts.erp.dailyclosing.service;

import com.autoparts.erp.dailyclosing.dto.DailyClosingTransactionDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
public class DailyClosingTransactionsService {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final ZoneId businessZone;

    public DailyClosingTransactionsService(
            NamedParameterJdbcTemplate jdbcTemplate,
            @Value("${app.business.time-zone:Asia/Kolkata}") String timeZone
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.businessZone = ZoneId.of(timeZone);
    }

    private static final RowMapper<DailyClosingTransactionDto> MAPPER = (rs, rowNum) -> {
        Timestamp ts = rs.getTimestamp("tx_timestamp");
        return new DailyClosingTransactionDto(
                ts == null ? null : ts.toInstant(),
                rs.getString("tx_number"),
                rs.getString("tx_type"),
                rs.getString("ref_doc"),
                rs.getString("payment_method"),
                rs.getString("cash_account"),
                rs.getBigDecimal("amount"),
                rs.getString("username"),
                rs.getString("status")
        );
    };

    public List<DailyClosingTransactionDto> findTransactionsForBusinessDate(LocalDate businessDate) {
        var start = Timestamp.from(businessDate.atStartOfDay(businessZone).toInstant());
        var end = Timestamp.from(businessDate.plusDays(1).atStartOfDay(businessZone).toInstant());

        String sql = """
                SELECT sp.payment_date AS tx_timestamp,
                       COALESCE(sp.reference_number, sp.uuid::text) AS tx_number,
                       'SALE_PAYMENT' AS tx_type,
                       s.invoice_number AS ref_doc,
                       sp.payment_method AS payment_method,
                       COALESCE(sp.fund_type, CASE WHEN sp.payment_method = 'CASH' THEN 'PETTY_CASH' ELSE 'ACCOUNT' END) AS cash_account,
                       sp.amount AS amount,
                       COALESCE(u.username, 'system') AS username,
                       s.status AS status
                FROM sales_payments sp
                JOIN sales s ON s.id = sp.sale_id
                LEFT JOIN users u ON u.id = sp.created_by
                WHERE sp.payment_date >= :start AND sp.payment_date < :end
                  AND s.status = 'COMPLETED'

                UNION ALL

                SELECT sr.refund_date AS tx_timestamp,
                       COALESCE(sr.reference_number, sr.uuid::text) AS tx_number,
                       'SALES_REFUND' AS tx_type,
                       s.invoice_number AS ref_doc,
                       sr.refund_method AS payment_method,
                       COALESCE(sr.fund_type, CASE WHEN sr.refund_method = 'CASH' THEN 'PETTY_CASH' ELSE 'ACCOUNT' END) AS cash_account,
                       sr.amount AS amount,
                       COALESCE(u.username, 'system') AS username,
                       'COMPLETED' AS status
                FROM sales_refunds sr
                JOIN sales_returns ret ON ret.id = sr.sales_return_id
                JOIN sales s ON s.id = ret.sale_id
                LEFT JOIN users u ON u.id = sr.created_by
                WHERE sr.refund_date >= :start AND sr.refund_date < :end

                UNION ALL

                SELECT pp.payment_date AS tx_timestamp,
                       COALESCE(pp.reference_number, pp.uuid::text) AS tx_number,
                       'PURCHASE_PAYMENT' AS tx_type,
                       p.purchase_number AS ref_doc,
                       pp.payment_method AS payment_method,
                       COALESCE(pp.fund_type, CASE WHEN pp.payment_method = 'CASH' THEN 'PETTY_CASH' ELSE 'ACCOUNT' END) AS cash_account,
                       pp.amount AS amount,
                       COALESCE(u.username, 'system') AS username,
                       p.status AS status
                FROM purchase_payments pp
                JOIN purchases p ON p.id = pp.purchase_id
                LEFT JOIN users u ON u.id = pp.created_by
                WHERE pp.payment_date >= :start AND pp.payment_date < :end

                UNION ALL

                SELECT e.created_at AS tx_timestamp,
                       COALESCE(e.reference_number, e.uuid::text) AS tx_number,
                       'EXPENSE' AS tx_type,
                       e.title AS ref_doc,
                       e.payment_method AS payment_method,
                       COALESCE(e.fund_type, CASE WHEN e.payment_method = 'CASH' THEN 'PETTY_CASH' ELSE 'ACCOUNT' END) AS cash_account,
                       e.amount AS amount,
                       COALESCE(u.username, 'system') AS username,
                       e.status AS status
                FROM expenses e
                LEFT JOIN users u ON u.id = e.created_by
                WHERE e.expense_date = :businessDate AND e.status = 'ACTIVE'

                UNION ALL

                SELECT m.created_at AS tx_timestamp,
                       COALESCE(m.reference_number, m.uuid::text) AS tx_number,
                       m.source_type AS tx_type,
                       m.description AS ref_doc,
                       'CASH' AS payment_method,
                       COALESCE(m.fund_type, 'PETTY_CASH') AS cash_account,
                       m.amount AS amount,
                       COALESCE(u.username, 'system') AS username,
                       m.movement_type AS status
                FROM cash_register_movements m
                LEFT JOIN users u ON u.id = m.created_by
                WHERE m.created_at >= :start AND m.created_at < :end
                  AND m.source_type IN ('MANUAL', 'ADJUSTMENT', 'FUND_TRANSFER')

                ORDER BY tx_timestamp DESC
                """;

        return jdbcTemplate.query(sql, new MapSqlParameterSource()
                .addValue("start", start)
                .addValue("end", end)
                .addValue("businessDate", businessDate), MAPPER);
    }
}
