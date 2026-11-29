package com.autoparts.erp.ai.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Shared natural-language date period resolver for ERP queries. */
@Component
public class BusinessDateRangeResolver {

    public record DateRange(LocalDate startDate, LocalDate endDate, String label) {}

    private final ZoneId zoneId;
    private final int financialYearStartMonth;

    public BusinessDateRangeResolver(
            @Value("${app.business.timezone:Asia/Kolkata}") String timezone,
            @Value("${app.business.financial-year-start-month:4}") int financialYearStartMonth) {
        this.zoneId = ZoneId.of(timezone);
        this.financialYearStartMonth = Math.max(1, Math.min(12, financialYearStartMonth));
    }

    public Optional<DateRange> resolve(String text) {
        if (!StringUtils.hasText(text)) return Optional.empty();
        String q = text.toLowerCase(Locale.ROOT).replaceAll("\\bto\\s+day\\b", "today");
        LocalDate today = LocalDate.now(zoneId);

        if (q.matches("(?s).*\\btoday\\b.*")) return range(today, today, "Today");
        if (q.matches("(?s).*\\byesterday\\b.*")) return range(today.minusDays(1), today.minusDays(1), "Yesterday");
        if (q.matches("(?s).*\\blast\\s+7\\s+days?\\b.*")) return range(today.minusDays(6), today, "Last 7 days");
        if (q.matches("(?s).*\\blast\\s+30\\s+days?\\b.*")) return range(today.minusDays(29), today, "Last 30 days");
        if (q.matches("(?s).*\\bthis\\s+week\\b.*")) return range(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), today, "This week");
        if (q.matches("(?s).*\\blast\\s+week\\b.*")) {
            LocalDate end = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusDays(1);
            return range(end.minusDays(6), end, "Last week");
        }
        if (q.matches("(?s).*\\bthis\\s+month\\b.*")) return range(today.withDayOfMonth(1), today, "This month");
        if (q.matches("(?s).*\\blast\\s+month\\b.*")) {
            LocalDate first = today.withDayOfMonth(1).minusMonths(1);
            return range(first, first.with(TemporalAdjusters.lastDayOfMonth()), "Last month");
        }
        if (q.matches("(?s).*\\bthis\\s+year\\b.*")) return range(today.withDayOfYear(1), today, "This year");
        if (q.matches("(?s).*\\blast\\s+year\\b.*")) {
            LocalDate first = today.minusYears(1).withDayOfYear(1);
            return range(first, first.with(TemporalAdjusters.lastDayOfYear()), "Last year");
        }
        if (q.matches("(?s).*\\bthis\\s+(?:financial|fiscal)\\s+year\\b.*")) {
            LocalDate first = financialYearStart(today);
            return range(first, today, "This financial year");
        }
        if (q.matches("(?s).*\\bprevious\\s+(?:financial|fiscal)\\s+year\\b.*")
                || q.matches("(?s).*\\blast\\s+(?:financial|fiscal)\\s+year\\b.*")) {
            LocalDate currentStart = financialYearStart(today);
            LocalDate first = currentStart.minusYears(1);
            return range(first, currentStart.minusDays(1), "Previous financial year");
        }
        return Optional.empty();
    }

    private LocalDate financialYearStart(LocalDate date) {
        LocalDate start = LocalDate.of(date.getYear(), financialYearStartMonth, 1);
        return date.isBefore(start) ? start.minusYears(1) : start;
    }

    private Optional<DateRange> range(LocalDate start, LocalDate end, String label) {
        return Optional.of(new DateRange(start, end, label));
    }
}
