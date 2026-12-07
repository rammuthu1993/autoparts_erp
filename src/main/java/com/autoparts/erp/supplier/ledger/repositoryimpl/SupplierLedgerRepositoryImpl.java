package com.autoparts.erp.supplier.ledger.repositoryimpl;

import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.supplier.ledger.dto.SupplierLedgerEntry;
import com.autoparts.erp.supplier.ledger.dto.SupplierLedgerSummary;
import com.autoparts.erp.supplier.ledger.repository.SupplierLedgerRepository;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class SupplierLedgerRepositoryImpl
        implements SupplierLedgerRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public SupplierLedgerRepositoryImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private final RowMapper<SupplierLedgerEntry> entryRowMapper =
            (rs, rowNum) -> {
                String ft = rs.getString("fund_type");
                return new SupplierLedgerEntry(
                        rs.getObject("transaction_uuid", UUID.class),
                        rs.getString("transaction_type"),
                        ft != null ? FundType.valueOf(ft) : null,
                        rs.getString("reference_number"),
                        rs.getObject("transaction_date", LocalDate.class),
                        rs.getBigDecimal("purchase_amount"),
                        rs.getBigDecimal("payment_amount"),
                        rs.getBigDecimal("purchase_return_amount"),
                        rs.getBigDecimal("balance")
                );
            };

    @Override
    public Optional<SupplierInfo> findSupplierByUuid(UUID supplierUuid) {

        String sql = """
                SELECT id, uuid, supplier_name
                FROM suppliers
                WHERE uuid = :supplierUuid
                """;

        return jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("supplierUuid", supplierUuid),
                (rs, rowNum) -> new SupplierInfo(
                        rs.getLong("id"),
                        rs.getObject("uuid", UUID.class),
                        rs.getString("supplier_name")
                )
        ).stream().findFirst();
    }

    /**
     * Opening balance =
     * purchases before fromDate
     * - payments before fromDate
     * - purchase returns before fromDate.
     */
    @Override
    public BigDecimal getOpeningBalance(
            Long supplierId,
            LocalDate fromDate
    ) {

        if (fromDate == null) {
            return BigDecimal.ZERO;
        }

        String sql = """
                SELECT COALESCE(SUM(transaction_amount), 0)
                FROM (
                    SELECT p.grand_total AS transaction_amount
                    FROM purchases p
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND p.purchase_date < :fromDate

                    UNION ALL

                    SELECT -pp.amount AS transaction_amount
                    FROM purchase_payments pp
                    JOIN purchases p ON p.id = pp.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND CAST(pp.payment_date AS DATE) < :fromDate

                    UNION ALL

                    SELECT -pr.total_return_amount AS transaction_amount
                    FROM purchase_returns pr
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND CAST(pr.return_date AS DATE) < :fromDate

                    UNION ALL

                    SELECT sr.amount AS transaction_amount
                    FROM supplier_refunds sr
                    JOIN supplier_credits sc ON sc.id = sr.supplier_credit_id
                    JOIN purchase_returns pr ON pr.id = sc.purchase_return_id
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND CAST(sr.refund_date AS DATE) < :fromDate
                ) transactions
                """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("supplierId", supplierId)
                .addValue("fromDate", fromDate);

        BigDecimal result = jdbcTemplate.queryForObject(
                sql,
                params,
                BigDecimal.class
        );

        return result != null ? result : BigDecimal.ZERO;
    }

    @Override
    public SupplierLedgerSummary getSummary(
            SupplierInfo supplier,
            LocalDate fromDate,
            LocalDate toDate,
            BigDecimal openingBalance
    ) {

        String sql = """
                SELECT
                    COALESCE(SUM(purchase_amount), 0)
                        AS total_purchases,
                    COALESCE(SUM(payment_amount), 0)
                        AS total_payments,
                    COALESCE(SUM(purchase_return_amount), 0)
                        AS total_purchase_returns,
                    COALESCE(SUM(supplier_refund_amount), 0)
                        AS total_supplier_refunds
                FROM (

                    -- Purchases
                    SELECT
                        p.grand_total AS purchase_amount,
                        0::numeric AS payment_amount,
                        0::numeric AS purchase_return_amount,
                        0::numeric AS supplier_refund_amount
                    FROM purchases p
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND (CAST(:fromDate AS DATE) IS NULL OR p.purchase_date >= CAST(:fromDate AS DATE))
                      AND (CAST(:toDate AS DATE) IS NULL OR p.purchase_date <= CAST(:toDate AS DATE))

                    UNION ALL

                    -- Payments
                    SELECT
                        0::numeric AS purchase_amount,
                        pp.amount AS payment_amount,
                        0::numeric AS purchase_return_amount,
                        0::numeric AS supplier_refund_amount
                    FROM purchase_payments pp
                    JOIN purchases p ON p.id = pp.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND (CAST(:fromDate AS DATE) IS NULL OR CAST(pp.payment_date AS DATE) >= CAST(:fromDate AS DATE))
                      AND (CAST(:toDate AS DATE) IS NULL OR CAST(pp.payment_date AS DATE) <= CAST(:toDate AS DATE))

                    UNION ALL

                    -- Purchase returns
                    SELECT
                        0::numeric AS purchase_amount,
                        0::numeric AS payment_amount,
                        pr.total_return_amount AS purchase_return_amount,
                        0::numeric AS supplier_refund_amount
                    FROM purchase_returns pr
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND (CAST(:fromDate AS DATE) IS NULL OR CAST(pr.return_date AS DATE) >= CAST(:fromDate AS DATE))
                      AND (CAST(:toDate AS DATE) IS NULL OR CAST(pr.return_date AS DATE) <= CAST(:toDate AS DATE))

                    UNION ALL

                    -- Supplier refunds (cash/bank received back settles supplier credit)
                    SELECT
                        0::numeric AS purchase_amount,
                        0::numeric AS payment_amount,
                        0::numeric AS purchase_return_amount,
                        sr.amount AS supplier_refund_amount
                    FROM supplier_refunds sr
                    JOIN supplier_credits sc ON sc.id = sr.supplier_credit_id
                    JOIN purchase_returns pr ON pr.id = sc.purchase_return_id
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND (CAST(:fromDate AS DATE) IS NULL OR CAST(sr.refund_date AS DATE) >= CAST(:fromDate AS DATE))
                      AND (CAST(:toDate AS DATE) IS NULL OR CAST(sr.refund_date AS DATE) <= CAST(:toDate AS DATE))

                ) transactions
                """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("supplierId", supplier.id())
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate);

        return jdbcTemplate.queryForObject(
                sql,
                params,
                (rs, rowNum) -> {

                    BigDecimal purchases =
                            rs.getBigDecimal("total_purchases");

                    BigDecimal payments =
                            rs.getBigDecimal("total_payments");

                    BigDecimal purchaseReturns =
                            rs.getBigDecimal("total_purchase_returns");

                    BigDecimal supplierRefunds =
                            rs.getBigDecimal("total_supplier_refunds");

                    BigDecimal closingBalance = openingBalance
                            .add(purchases)
                            .add(supplierRefunds)
                            .subtract(payments)
                            .subtract(purchaseReturns);

                    return new SupplierLedgerSummary(
                            supplier.uuid(),
                            supplier.supplierName(),
                            fromDate,
                            toDate,
                            openingBalance,
                            purchases,
                            payments,
                            purchaseReturns,
                            closingBalance
                    );
                }
        );
    }

    @Override
    public List<SupplierLedgerEntry> findEntries(
            Long supplierId,
            LocalDate fromDate,
            LocalDate toDate,
            BigDecimal openingBalance,
            int limit,
            int offset
    ) {
        return findEntries(supplierId, fromDate, toDate, null, openingBalance, limit, offset);
    }

    @Override
    public List<SupplierLedgerEntry> findEntries(
            Long supplierId,
            LocalDate fromDate,
            LocalDate toDate,
            FundType fundType,
            BigDecimal openingBalance,
            int limit,
            int offset
    ) {

        String sql = """
                WITH transactions AS (

                    -- Purchases
                    SELECT
                        p.uuid AS transaction_uuid,
                        'PURCHASE' AS transaction_type,
                        NULL::varchar AS fund_type,
                        p.purchase_number AS reference_number,
                        p.purchase_date AS transaction_date,
                        p.grand_total AS purchase_amount,
                        0::numeric AS payment_amount,
                        0::numeric AS purchase_return_amount,
                        p.grand_total AS signed_amount,
                        1 AS sort_order,
                        p.id AS sort_id
                    FROM purchases p
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'

                    UNION ALL

                    -- Payments
                    SELECT
                        pp.uuid AS transaction_uuid,
                        'PAYMENT' AS transaction_type,
                        pp.fund_type AS fund_type,
                        COALESCE(
                            pp.reference_number,
                            p.purchase_number
                        ) AS reference_number,
                        CAST(pp.payment_date AS DATE) AS transaction_date,
                        0::numeric AS purchase_amount,
                        pp.amount AS payment_amount,
                        0::numeric AS purchase_return_amount,
                        -pp.amount AS signed_amount,
                        2 AS sort_order,
                        pp.id AS sort_id
                    FROM purchase_payments pp
                    JOIN purchases p ON p.id = pp.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'

                    UNION ALL

                    -- Purchase returns
                    SELECT
                        pr.uuid AS transaction_uuid,
                        'PURCHASE_RETURN' AS transaction_type,
                        NULL::varchar AS fund_type,
                        pr.return_number AS reference_number,
                        CAST(pr.return_date AS DATE) AS transaction_date,
                        0::numeric AS purchase_amount,
                        0::numeric AS payment_amount,
                        pr.total_return_amount AS purchase_return_amount,
                        -pr.total_return_amount AS signed_amount,
                        3 AS sort_order,
                        pr.id AS sort_id
                    FROM purchase_returns pr
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'

                    UNION ALL

                    -- Supplier refunds
                    SELECT
                        sr.uuid AS transaction_uuid,
                        'SUPPLIER_REFUND' AS transaction_type,
                        sr.fund_type AS fund_type,
                        COALESCE(
                            sr.reference_number,
                            pr.return_number
                        ) AS reference_number,
                        CAST(sr.refund_date AS DATE) AS transaction_date,
                        sr.amount AS purchase_amount,
                        0::numeric AS payment_amount,
                        0::numeric AS purchase_return_amount,
                        sr.amount AS signed_amount,
                        4 AS sort_order,
                        sr.id AS sort_id
                    FROM supplier_refunds sr
                    JOIN supplier_credits sc ON sc.id = sr.supplier_credit_id
                    JOIN purchase_returns pr ON pr.id = sc.purchase_return_id
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                ),

                period_transactions AS (
                    SELECT *
                    FROM transactions
                    WHERE (CAST(:fromDate AS DATE) IS NULL OR transaction_date >= CAST(:fromDate AS DATE))
                      AND (CAST(:toDate AS DATE) IS NULL OR transaction_date <= CAST(:toDate AS DATE))
                      AND (CAST(:fundType AS VARCHAR) IS NULL OR fund_type = :fundType)
                ),

                running AS (
                    SELECT
                        *,
                        CAST(:openingBalance AS NUMERIC) + SUM(signed_amount) OVER (
                            ORDER BY
                                transaction_date,
                                sort_order,
                                sort_id
                            ROWS BETWEEN UNBOUNDED PRECEDING
                                     AND CURRENT ROW
                        ) AS balance
                    FROM period_transactions
                )

                SELECT
                    transaction_uuid,
                    transaction_type,
                    fund_type,
                    reference_number,
                    transaction_date,
                    purchase_amount,
                    payment_amount,
                    purchase_return_amount,
                    balance
                FROM running
                ORDER BY
                    transaction_date DESC,
                    sort_order DESC,
                    sort_id DESC
                LIMIT :limit OFFSET :offset
                """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("supplierId", supplierId)
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("fundType", fundType != null ? fundType.name() : null)
                .addValue("openingBalance", openingBalance)
                .addValue("limit", limit)
                .addValue("offset", offset);

        return jdbcTemplate.query(
                sql,
                params,
                entryRowMapper
        );
    }

    @Override
    public long countEntries(
            Long supplierId,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        return countEntries(supplierId, fromDate, toDate, null);
    }

    @Override
    public long countEntries(
            Long supplierId,
            LocalDate fromDate,
            LocalDate toDate,
            FundType fundType
    ) {

        String sql = """
                SELECT COUNT(*)
                FROM (

                    SELECT p.id, NULL::varchar AS fund_type
                    FROM purchases p
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND (CAST(:fromDate AS DATE) IS NULL OR p.purchase_date >= CAST(:fromDate AS DATE))
                      AND (CAST(:toDate AS DATE) IS NULL OR p.purchase_date <= CAST(:toDate AS DATE))

                    UNION ALL

                    SELECT pp.id, pp.fund_type AS fund_type
                    FROM purchase_payments pp
                    JOIN purchases p ON p.id = pp.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND (CAST(:fromDate AS DATE) IS NULL OR CAST(pp.payment_date AS DATE) >= CAST(:fromDate AS DATE))
                      AND (CAST(:toDate AS DATE) IS NULL OR CAST(pp.payment_date AS DATE) <= CAST(:toDate AS DATE))

                    UNION ALL

                    SELECT pr.id, NULL::varchar AS fund_type
                    FROM purchase_returns pr
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND (CAST(:fromDate AS DATE) IS NULL OR CAST(pr.return_date AS DATE) >= CAST(:fromDate AS DATE))
                      AND (CAST(:toDate AS DATE) IS NULL OR CAST(pr.return_date AS DATE) <= CAST(:toDate AS DATE))

                    UNION ALL

                    SELECT sr.id, sr.fund_type AS fund_type
                    FROM supplier_refunds sr
                    JOIN supplier_credits sc ON sc.id = sr.supplier_credit_id
                    JOIN purchase_returns pr ON pr.id = sc.purchase_return_id
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE p.supplier_id = :supplierId
                      AND p.status = 'RECEIVED'
                      AND (CAST(:fromDate AS DATE) IS NULL OR CAST(sr.refund_date AS DATE) >= CAST(:fromDate AS DATE))
                      AND (CAST(:toDate AS DATE) IS NULL OR CAST(sr.refund_date AS DATE) <= CAST(:toDate AS DATE))

                ) transactions
                WHERE (CAST(:fundType AS VARCHAR) IS NULL OR fund_type = :fundType)
                """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("supplierId", supplierId)
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("fundType", fundType != null ? fundType.name() : null);

        Long count = jdbcTemplate.queryForObject(
                sql,
                params,
                Long.class
        );

        return count != null ? count : 0L;
    }
}
