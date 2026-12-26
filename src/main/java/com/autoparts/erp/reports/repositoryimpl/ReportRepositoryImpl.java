package com.autoparts.erp.reports.repositoryimpl;

import com.autoparts.erp.reports.dto.DashboardSummaryResponse.ExpenseSummary;
import com.autoparts.erp.reports.dto.DashboardSummaryResponse.FundBreakdown;
import com.autoparts.erp.reports.dto.DashboardSummaryResponse.FundSummary;
import com.autoparts.erp.reports.dto.DashboardSummaryResponse.PurchaseSummary;
import com.autoparts.erp.reports.dto.DashboardSummaryResponse.SalesSummary;
import com.autoparts.erp.reports.repository.ReportRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.List;
import com.autoparts.erp.reports.dto.BusinessTrendResponse.TrendPoint;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.ZoneId;
@Repository
public class ReportRepositoryImpl implements ReportRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ReportRepositoryImpl(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // -------------------------------------------------
    // SALES SUMMARY
    // -------------------------------------------------

    @Override
    public SalesSummary getSalesSummary(
            LocalDate fromDate,
            LocalDate toDate,
            OffsetDateTime fromTimestamp,
            OffsetDateTime toTimestamp) {

        var params = new MapSqlParameterSource()
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("fromTimestamp", fromTimestamp)
                .addValue("toTimestamp", toTimestamp)
                .addValue("businessTimeZone", "Asia/Kolkata");

        String invoiceSql = """
                SELECT
                    COUNT(*) AS invoice_count,
                    COUNT(*) FILTER (WHERE COALESCE(balance_amount, 0) > 0 AND payment_status <> 'SETTLED') AS outstanding_invoice_count,
                    COALESCE(SUM(grand_total), 0) AS invoice_total,
                    COALESCE(SUM(paid_amount), 0) AS paid_total,
                    COALESCE(SUM(balance_amount) FILTER (WHERE payment_status <> 'SETTLED'), 0) AS outstanding_total
                FROM sales
                WHERE sale_date >= :fromDate
                  AND sale_date <= :toDate
                  AND status = 'COMPLETED'
                """;

        InvoiceTotals invoices = jdbc.queryForObject(
                invoiceSql,
                params,
                (rs, rowNum) -> new InvoiceTotals(
                        rs.getLong("invoice_count"),
                        rs.getLong("outstanding_invoice_count"),
                        rs.getBigDecimal("invoice_total"),
                        rs.getBigDecimal("paid_total"),
                        rs.getBigDecimal("outstanding_total")
                )
        );

        String paymentSql = """
                SELECT
                    COALESCE(SUM(sp.amount) FILTER (WHERE sp.payment_method <> 'CREDIT'), 0) AS collection_total,

                    COALESCE(SUM(sp.amount) FILTER (
                        WHERE sp.payment_method = 'CASH'
                    ), 0) AS cash_total,

                    COALESCE(SUM(sp.amount) FILTER (
                        WHERE sp.payment_method = 'UPI'
                    ), 0) AS upi_total,

                    COALESCE(SUM(sp.amount) FILTER (
                        WHERE sp.payment_method = 'CARD'
                    ), 0) AS card_total,

                    COALESCE(SUM(sp.amount) FILTER (
                        WHERE sp.payment_method = 'BANK'
                    ), 0) AS bank_total,

                    COALESCE(SUM(sp.amount) FILTER (
                        WHERE sp.payment_method = 'CREDIT'
                    ), 0) AS credit_total

                FROM sales_payments sp

                JOIN sales s
                    ON s.id = sp.sale_id

                WHERE sp.payment_date >= :fromTimestamp
                  AND sp.payment_date < :toTimestamp
                  AND s.status = 'COMPLETED'
                """;

        PaymentTotals payments = jdbc.queryForObject(
                paymentSql,
                params,
                (rs, rowNum) -> new PaymentTotals(
                        rs.getBigDecimal("collection_total"),
                        rs.getBigDecimal("cash_total"),
                        rs.getBigDecimal("upi_total"),
                        rs.getBigDecimal("card_total"),
                        rs.getBigDecimal("bank_total"),
                        rs.getBigDecimal("credit_total")
                )
        );

        String refundSql = """
                SELECT COALESCE(SUM(sr.amount), 0) AS refund_total
                FROM sales_refunds sr
                JOIN sales_returns sret ON sret.id = sr.sales_return_id
                JOIN sales s ON s.id = sret.sale_id
                WHERE sr.refund_date >= :fromTimestamp
                  AND sr.refund_date < :toTimestamp
                  AND sr.payment_method <> 'CREDIT'
                  AND s.status = 'COMPLETED'
                """;

        BigDecimal refundTotal = jdbc.queryForObject(refundSql, params, BigDecimal.class);
        if (refundTotal == null) refundTotal = BigDecimal.ZERO;
        BigDecimal netCollectionTotal = payments.total().subtract(refundTotal);

        return new SalesSummary(
                invoices.invoiceCount(),
                invoices.outstandingInvoiceCount(),
                invoices.invoiceTotal(),
                invoices.paidTotal(),
                invoices.outstandingTotal(),
                payments.total(),
                refundTotal,
                netCollectionTotal,
                payments.cash(),
                payments.upi(),
                payments.card(),
                payments.bank(),
                payments.credit()
        );
    }

    // -------------------------------------------------
    // PURCHASE SUMMARY
    // -------------------------------------------------

    @Override
    public PurchaseSummary getPurchaseSummary(
            LocalDate fromDate,
            LocalDate toDate,
            OffsetDateTime fromTimestamp,
            OffsetDateTime toTimestamp) {

        var params = new MapSqlParameterSource()
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("fromTimestamp", fromTimestamp)
                .addValue("toTimestamp", toTimestamp);

        String purchaseSql = """
                WITH gross AS (
                    SELECT COUNT(*) AS purchase_count,
                           COALESCE(SUM(grand_total), 0) AS purchase_total
                    FROM purchases
                    WHERE purchase_date >= :fromDate
                      AND purchase_date <= :toDate
                      AND status = 'RECEIVED'
                ),
                returned AS (
                    SELECT COALESCE(SUM(pr.total_return_amount), 0) AS return_total
                    FROM purchase_returns pr
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE pr.return_date >= :fromTimestamp
                      AND pr.return_date < :toTimestamp
                      AND p.status = 'RECEIVED'
                )
                SELECT gross.purchase_count,
                       gross.purchase_total,
                       returned.return_total,
                       GREATEST(gross.purchase_total - returned.return_total, 0) AS net_purchase_total
                FROM gross CROSS JOIN returned
                """;

        PurchaseTotals purchases = jdbc.queryForObject(
                purchaseSql,
                params,
                (rs, rowNum) -> new PurchaseTotals(
                        rs.getLong("purchase_count"),
                        rs.getBigDecimal("purchase_total"),
                        rs.getBigDecimal("return_total"),
                        rs.getBigDecimal("net_purchase_total")
                )
        );

        String paymentSql = """
                SELECT
                    COALESCE(SUM(pp.amount), 0) AS payment_total,

                    COALESCE(SUM(pp.amount) FILTER (
                        WHERE pp.payment_method = 'CASH'
                    ), 0) AS cash_total,

                    COALESCE(SUM(pp.amount) FILTER (
                        WHERE pp.payment_method = 'UPI'
                    ), 0) AS upi_total,

                    COALESCE(SUM(pp.amount) FILTER (
                        WHERE pp.payment_method = 'CARD'
                    ), 0) AS card_total,

                    COALESCE(SUM(pp.amount) FILTER (
                        WHERE pp.payment_method = 'BANK'
                    ), 0) AS bank_total

                FROM purchase_payments pp

                JOIN purchases p
                    ON p.id = pp.purchase_id

                WHERE pp.payment_date >= :fromTimestamp
                  AND pp.payment_date < :toTimestamp
                  AND p.status = 'RECEIVED'
                """;

        PurchasePaymentTotals payments = jdbc.queryForObject(
                paymentSql,
                params,
                (rs, rowNum) -> new PurchasePaymentTotals(
                        rs.getBigDecimal("payment_total"),
                        rs.getBigDecimal("cash_total"),
                        rs.getBigDecimal("upi_total"),
                        rs.getBigDecimal("card_total"),
                        rs.getBigDecimal("bank_total")
                )
        );

        return new PurchaseSummary(
                purchases.purchaseCount(),
                purchases.purchaseTotal(),
                purchases.returnTotal(),
                purchases.netPurchaseTotal(),
                payments.total(),
                payments.cash(),
                payments.upi(),
                payments.card(),
                payments.bank()
        );
    }

    // -------------------------------------------------
    // EXPENSE SUMMARY
    // -------------------------------------------------

    @Override
    public ExpenseSummary getExpenseSummary(
            LocalDate fromDate,
            LocalDate toDate) {

        Map<String, LocalDate> params = Map.of(
                "fromDate", fromDate,
                "toDate", toDate
        );

        String sql = """
                SELECT
                    COUNT(*) AS expense_count,
                    COALESCE(SUM(amount), 0) AS expense_total,

                    COALESCE(SUM(amount) FILTER (
                        WHERE payment_method = 'CASH'
                    ), 0) AS cash_total,

                    COALESCE(SUM(amount) FILTER (
                        WHERE payment_method = 'UPI'
                    ), 0) AS upi_total,

                    COALESCE(SUM(amount) FILTER (
                        WHERE payment_method = 'CARD'
                    ), 0) AS card_total,

                    COALESCE(SUM(amount) FILTER (
                        WHERE payment_method = 'BANK'
                    ), 0) AS bank_total

                FROM expenses

                WHERE expense_date >= :fromDate
                  AND expense_date <= :toDate
                  AND status = 'ACTIVE'
                """;

        return jdbc.queryForObject(
                sql,
                params,
                (rs, rowNum) -> new ExpenseSummary(
                        rs.getLong("expense_count"),
                        rs.getBigDecimal("expense_total"),
                        rs.getBigDecimal("cash_total"),
                        rs.getBigDecimal("upi_total"),
                        rs.getBigDecimal("card_total"),
                        rs.getBigDecimal("bank_total")
                )
        );
    }

    @Override
    public List<TrendPoint> getBusinessTrends(
            LocalDate fromDate, LocalDate toDate, String bucket, String businessTimeZone) {
        var params = new MapSqlParameterSource()
                .addValue("fromDate", fromDate)
                .addValue("toDate", toDate)
                .addValue("fromTimestamp", fromDate.atStartOfDay(ZoneId.of(businessTimeZone)).toOffsetDateTime())
                .addValue("toTimestamp", toDate.plusDays(1).atStartOfDay(ZoneId.of(businessTimeZone)).toOffsetDateTime())
                .addValue("bucket", bucket)
                .addValue("businessTimeZone", businessTimeZone);
        String sql = """
                WITH periods AS (
                    SELECT generate_series(
                        date_trunc(:bucket, CAST(:fromDate AS timestamp)),
                        date_trunc(:bucket, CAST(:toDate AS timestamp)),
                        CASE :bucket WHEN 'day' THEN interval '1 day'
                                     WHEN 'week' THEN interval '1 week'
                                     WHEN 'month' THEN interval '1 month'
                                     ELSE interval '1 year' END
                    )::date AS period_start
                ),
                sales_data AS (
                    SELECT date_trunc(:bucket, s.sale_date::timestamp)::date period_start,
                           COUNT(*) invoice_count, COALESCE(SUM(s.grand_total), 0) sales_revenue
                    FROM sales s WHERE s.sale_date BETWEEN :fromDate AND :toDate
                      AND s.status = 'COMPLETED' GROUP BY 1
                ),
                collection_data AS (
                    SELECT date_trunc(:bucket, (sp.payment_date AT TIME ZONE :businessTimeZone))::date period_start,
                           COALESCE(SUM(sp.amount) FILTER (WHERE sp.payment_method <> 'CREDIT'), 0) collections
                    FROM sales_payments sp JOIN sales s ON s.id = sp.sale_id
                    WHERE sp.payment_date >= :fromTimestamp AND sp.payment_date < :toTimestamp
                      AND s.status = 'COMPLETED' GROUP BY 1
                ),
                refund_data AS (
                    SELECT date_trunc(:bucket, (sr.refund_date AT TIME ZONE :businessTimeZone))::date period_start,
                           COALESCE(SUM(sr.amount), 0) refunds
                    FROM sales_refunds sr
                    JOIN sales_returns sret ON sret.id = sr.sales_return_id
                    JOIN sales s ON s.id = sret.sale_id
                    WHERE sr.refund_date >= :fromTimestamp AND sr.refund_date < :toTimestamp
                      AND sr.payment_method <> 'CREDIT' AND s.status = 'COMPLETED' GROUP BY 1
                ),
                purchase_data AS (
                    SELECT date_trunc(:bucket, p.purchase_date::timestamp)::date period_start,
                           COUNT(*) purchase_count, COALESCE(SUM(p.grand_total), 0) purchase_value
                    FROM purchases p WHERE p.purchase_date BETWEEN :fromDate AND :toDate
                      AND p.status = 'RECEIVED' GROUP BY 1
                ),
                purchase_return_data AS (
                    SELECT date_trunc(:bucket, (pr.return_date AT TIME ZONE :businessTimeZone))::date period_start,
                           COALESCE(SUM(pr.total_return_amount), 0) purchase_returns
                    FROM purchase_returns pr
                    JOIN purchases p ON p.id = pr.purchase_id
                    WHERE pr.return_date >= :fromTimestamp AND pr.return_date < :toTimestamp
                      AND p.status = 'RECEIVED'
                    GROUP BY 1
                ),
                supplier_payment_data AS (
                    SELECT date_trunc(:bucket, (pp.payment_date AT TIME ZONE :businessTimeZone))::date period_start,
                           COALESCE(SUM(pp.amount), 0) supplier_payments
                    FROM purchase_payments pp JOIN purchases p ON p.id = pp.purchase_id
                    WHERE pp.payment_date >= :fromTimestamp AND pp.payment_date < :toTimestamp
                      AND p.status = 'RECEIVED' GROUP BY 1
                ),
                expense_data AS (
                    SELECT date_trunc(:bucket, e.expense_date::timestamp)::date period_start,
                           COALESCE(SUM(e.amount), 0) expenses
                    FROM expenses e WHERE e.expense_date BETWEEN :fromDate AND :toDate
                      AND e.status = 'ACTIVE' GROUP BY 1
                )
                SELECT periods.period_start,
                       COALESCE(s.invoice_count, 0) invoice_count,
                       COALESCE(s.sales_revenue, 0) sales_revenue,
                       COALESCE(c.collections, 0) collections,
                       COALESCE(r.refunds, 0) refunds,
                       COALESCE(p.purchase_count, 0) purchase_count,
                       COALESCE(p.purchase_value, 0) purchase_value,
                       COALESCE(pr.purchase_returns, 0) purchase_returns,
                       GREATEST(COALESCE(p.purchase_value, 0) - COALESCE(pr.purchase_returns, 0), 0) net_purchase_value,
                       COALESCE(sp.supplier_payments, 0) supplier_payments,
                       COALESCE(e.expenses, 0) expenses
                FROM periods
                LEFT JOIN sales_data s ON s.period_start = periods.period_start
                LEFT JOIN collection_data c ON c.period_start = periods.period_start
                LEFT JOIN refund_data r ON r.period_start = periods.period_start
                LEFT JOIN purchase_data p ON p.period_start = periods.period_start
                LEFT JOIN purchase_return_data pr ON pr.period_start = periods.period_start
                LEFT JOIN supplier_payment_data sp ON sp.period_start = periods.period_start
                LEFT JOIN expense_data e ON e.period_start = periods.period_start
                ORDER BY periods.period_start
                """;
        return jdbc.query(sql, params, (rs, rowNum) -> new TrendPoint(
                rs.getDate("period_start").toLocalDate(),
                rs.getLong("invoice_count"), rs.getBigDecimal("sales_revenue"),
                rs.getBigDecimal("collections"), rs.getBigDecimal("refunds"),
                rs.getLong("purchase_count"), rs.getBigDecimal("purchase_value"),
                rs.getBigDecimal("purchase_returns"), rs.getBigDecimal("net_purchase_value"),
                rs.getBigDecimal("supplier_payments"), rs.getBigDecimal("expenses")));
    }

    @Override
    public FundSummary getFundSummary(
            LocalDate fromDate,
            LocalDate toDate,
            OffsetDateTime fromTimestamp,
            OffsetDateTime toTimestamp) {
        FundBreakdown pettyCash = queryFundBreakdown("PETTY_CASH", fromTimestamp, toTimestamp);
        FundBreakdown account = queryFundBreakdown("ACCOUNT", fromTimestamp, toTimestamp);
        return new FundSummary(
                pettyCash,
                account,
                pettyCash.currentBalance().add(account.currentBalance()),
                pettyCash.transferOut().add(account.transferOut())
        );
    }

    private FundBreakdown queryFundBreakdown(
            String fundType,
            OffsetDateTime fromTimestamp,
            OffsetDateTime toTimestamp) {

        var params = new MapSqlParameterSource()
                .addValue("fundType", fundType)
                .addValue("fromTimestamp", fromTimestamp)
                .addValue("toTimestamp", toTimestamp);

        String sessionSql = """
                SELECT
                    EXISTS (
                        SELECT 1 FROM cash_register_sessions
                        WHERE fund_type = :fundType AND status = 'OPEN'
                    ) AS session_open,
                    COALESCE((
                        SELECT s.opening_balance
                                 + COALESCE((SELECT SUM(m.amount) FROM cash_register_movements m WHERE m.session_id = s.id AND m.movement_type = 'IN'), 0)
                                 - COALESCE((SELECT SUM(m.amount) FROM cash_register_movements m WHERE m.session_id = s.id AND m.movement_type = 'OUT'), 0)
                        FROM cash_register_sessions s
                        WHERE s.fund_type = :fundType AND s.status = 'OPEN'
                        ORDER BY s.opened_at DESC
                        LIMIT 1
                    ), COALESCE((
                        SELECT s.actual_closing_balance
                        FROM cash_register_sessions s
                        WHERE s.fund_type = :fundType AND s.status = 'CLOSED'
                        ORDER BY s.closed_at DESC
                        LIMIT 1
                    ), 0)) AS current_balance,
                    COALESCE((
                        SELECT s.opening_balance
                        FROM cash_register_sessions s
                        WHERE s.fund_type = :fundType
                          AND (s.status = 'OPEN' OR (s.opened_at >= :fromTimestamp AND s.opened_at < :toTimestamp))
                        ORDER BY CASE WHEN s.status = 'OPEN' THEN 0 ELSE 1 END, s.opened_at DESC
                        LIMIT 1
                    ), 0) AS opening_balance
                """;

        var sessionRow = jdbc.queryForMap(sessionSql, params);
        boolean sessionOpen = Boolean.TRUE.equals(sessionRow.get("session_open"));
        BigDecimal currentBalance = (BigDecimal) sessionRow.get("current_balance");
        BigDecimal openingBalance = (BigDecimal) sessionRow.get("opening_balance");

        String movementSql = """
                SELECT
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'IN'), 0) AS total_in,
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'OUT'), 0) AS total_out,
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'IN' AND source_type = 'SALE_PAYMENT'), 0) AS sales_in,
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'OUT' AND source_type = 'PURCHASE_PAYMENT'), 0) AS purchase_out,
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'OUT' AND source_type = 'EXPENSE'), 0) AS expense_out,
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'OUT' AND source_type IN ('SALES_REFUND', 'SALES_CANCELLATION_REFUND')), 0) AS refund_out,
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'IN' AND source_type = 'MANUAL'), 0) AS manual_in,
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'OUT' AND source_type = 'MANUAL'), 0) AS manual_out,
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'IN' AND source_type = 'FUND_TRANSFER'), 0) AS transfer_in,
                    COALESCE(SUM(amount) FILTER (WHERE movement_type = 'OUT' AND source_type = 'FUND_TRANSFER'), 0) AS transfer_out
                FROM cash_register_movements
                WHERE fund_type = :fundType
                  AND created_at >= :fromTimestamp
                  AND created_at < :toTimestamp
                """;

        return jdbc.queryForObject(
                movementSql,
                params,
                (rs, rowNum) -> new FundBreakdown(
                        currentBalance != null ? currentBalance : BigDecimal.ZERO,
                        openingBalance != null ? openingBalance : BigDecimal.ZERO,
                        rs.getBigDecimal("total_in"),
                        rs.getBigDecimal("total_out"),
                        rs.getBigDecimal("sales_in"),
                        rs.getBigDecimal("purchase_out"),
                        rs.getBigDecimal("expense_out"),
                        rs.getBigDecimal("refund_out"),
                        rs.getBigDecimal("manual_in"),
                        rs.getBigDecimal("manual_out"),
                        rs.getBigDecimal("transfer_in"),
                        rs.getBigDecimal("transfer_out"),
                        sessionOpen
                )
        );
    }

    // -------------------------------------------------
    // INTERNAL RECORDS
    // -------------------------------------------------

    private record InvoiceTotals(
            long invoiceCount,
            long outstandingInvoiceCount,
            BigDecimal invoiceTotal,
            BigDecimal paidTotal,
            BigDecimal outstandingTotal
    ) {}

    private record PaymentTotals(
            BigDecimal total,
            BigDecimal cash,
            BigDecimal upi,
            BigDecimal card,
            BigDecimal bank,
            BigDecimal credit
    ) {}

    private record PurchaseTotals(
            long purchaseCount,
            BigDecimal purchaseTotal,
            BigDecimal returnTotal,
            BigDecimal netPurchaseTotal
    ) {}

    private record PurchasePaymentTotals(
            BigDecimal total,
            BigDecimal cash,
            BigDecimal upi,
            BigDecimal card,
            BigDecimal bank
    ) {}
}