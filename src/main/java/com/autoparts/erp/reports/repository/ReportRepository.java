package com.autoparts.erp.reports.repository;

import com.autoparts.erp.reports.dto.DashboardSummaryResponse.ExpenseSummary;
import com.autoparts.erp.reports.dto.DashboardSummaryResponse.FundSummary;
import com.autoparts.erp.reports.dto.DashboardSummaryResponse.PurchaseSummary;
import com.autoparts.erp.reports.dto.DashboardSummaryResponse.SalesSummary;
import com.autoparts.erp.reports.dto.BusinessTrendResponse.TrendPoint;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public interface ReportRepository {
    SalesSummary getSalesSummary(LocalDate fromDate, LocalDate toDate,
            OffsetDateTime fromTimestamp, OffsetDateTime toTimestamp);
    PurchaseSummary getPurchaseSummary(LocalDate fromDate, LocalDate toDate,
            OffsetDateTime fromTimestamp, OffsetDateTime toTimestamp);
    ExpenseSummary getExpenseSummary(LocalDate fromDate, LocalDate toDate);
    default FundSummary getFundSummary(LocalDate fromDate, LocalDate toDate,
            OffsetDateTime fromTimestamp, OffsetDateTime toTimestamp) {
        return null;
    }
    List<TrendPoint> getBusinessTrends(LocalDate fromDate, LocalDate toDate,
            String bucket, String businessTimeZone);
}
