package com.autoparts.erp.reports.serviceimpl;

import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.common.exception.ClientValidationException;
import com.autoparts.erp.reports.dto.BusinessTrendResponse;
import com.autoparts.erp.reports.dto.DashboardSummaryResponse;
import com.autoparts.erp.reports.repository.ReportRepository;
import com.autoparts.erp.reports.service.ReportService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportServiceImpl implements ReportService {
    private final ReportRepository reportRepository;
    private final ZoneId businessZone;

    public ReportServiceImpl(ReportRepository reportRepository,
            @Value("${app.business.time-zone:Asia/Kolkata}") String businessTimeZone) {
        this.reportRepository = reportRepository;
        this.businessZone = ZoneId.of(businessTimeZone);
    }

    @Override
    @Transactional(readOnly = true)
    @RequiresPermission("DASHBOARD.VIEW")
    public DashboardSummaryResponse getDashboardSummary(LocalDate fromDate, LocalDate toDate) {
        validateDateRange(fromDate, toDate);
        var fromTimestamp = fromDate.atStartOfDay(businessZone).toOffsetDateTime();
        var toTimestamp = toDate.plusDays(1).atStartOfDay(businessZone).toOffsetDateTime();
        var sales = reportRepository.getSalesSummary(fromDate, toDate, fromTimestamp, toTimestamp);
        var purchases = reportRepository.getPurchaseSummary(fromDate, toDate, fromTimestamp, toTimestamp);
        var expenses = reportRepository.getExpenseSummary(fromDate, toDate);
        var funds = reportRepository.getFundSummary(fromDate, toDate, fromTimestamp, toTimestamp);
        return new DashboardSummaryResponse(fromDate, toDate, sales, purchases, expenses, funds);
    }

    @Override
    @Transactional(readOnly = true)
    @RequiresPermission("REPORTS.VIEW")
    public BusinessTrendResponse getBusinessTrends(LocalDate fromDate, LocalDate toDate, String groupBy) {
        validateDateRange(fromDate, toDate);
        if (ChronoUnit.DAYS.between(fromDate, toDate) > 3660) {
            throw new ClientValidationException("Report date range cannot exceed 10 years");
        }
        String bucket = groupBy == null ? "month" : groupBy.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("day", "week", "month", "year").contains(bucket)) {
            throw new ClientValidationException("groupBy must be DAY, WEEK, MONTH, or YEAR");
        }
        return new BusinessTrendResponse(fromDate, toDate, bucket.toUpperCase(Locale.ROOT),
                reportRepository.getBusinessTrends(fromDate, toDate, bucket, businessZone.getId()));
    }

    private void validateDateRange(LocalDate fromDate, LocalDate toDate) {
        if (fromDate == null || toDate == null || fromDate.isAfter(toDate)) {
            throw new ClientValidationException("A valid fromDate and toDate are required");
        }
    }
}
