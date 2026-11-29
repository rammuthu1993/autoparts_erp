package com.autoparts.erp.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

class BusinessDateRangeResolverTest {

    private final BusinessDateRangeResolver resolver =
            new BusinessDateRangeResolver("Asia/Kolkata", 4);

    @Test
    void normalizesCommonTodaySpacingTypo() {
        var range = resolver.resolve("to day sales").orElseThrow();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        assertEquals(today, range.startDate());
        assertEquals(today, range.endDate());
    }

    @Test
    void resolvesThisMonth() {
        var range = resolver.resolve("sales this month").orElseThrow();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        assertEquals(today.withDayOfMonth(1), range.startDate());
        assertEquals(today, range.endDate());
    }

    @Test
    void resolvesLastMonth() {
        var range = resolver.resolve("purchases last month").orElseThrow();
        LocalDate first = LocalDate.now(ZoneId.of("Asia/Kolkata"))
                .withDayOfMonth(1).minusMonths(1);
        assertEquals(first, range.startDate());
        assertEquals(first.lengthOfMonth(), range.endDate().getDayOfMonth());
    }

    @Test
    void returnsEmptyForUnrecognizedPeriod() {
        assertTrue(resolver.resolve("sales in a custom period").isEmpty());
    }
}
