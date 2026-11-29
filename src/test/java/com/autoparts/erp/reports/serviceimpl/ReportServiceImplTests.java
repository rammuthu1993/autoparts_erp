package com.autoparts.erp.reports.serviceimpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.autoparts.erp.common.exception.ClientValidationException;
import com.autoparts.erp.reports.dto.BusinessTrendResponse.TrendPoint;
import com.autoparts.erp.reports.repository.ReportRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ReportServiceImplTests {
    private ReportRepository repository;
    private ReportServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(ReportRepository.class);
        service = new ReportServiceImpl(repository, "Asia/Kolkata");
    }

    @Test
    void normalizesAndPassesSupportedTrendGrouping() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 28);
        when(repository.getBusinessTrends(from, to, "week", "Asia/Kolkata"))
                .thenReturn(List.of(new TrendPoint(from, 2, BigDecimal.TEN,
                        BigDecimal.ONE, BigDecimal.ZERO, 1, BigDecimal.TEN,
                        BigDecimal.ONE, BigDecimal.ZERO)));

        var response = service.getBusinessTrends(from, to, "WEEK");

        assertEquals("WEEK", response.groupBy());
        assertEquals(1, response.points().size());
        verify(repository).getBusinessTrends(from, to, "week", "Asia/Kolkata");
    }

    @Test
    void rejectsUnsupportedTrendGrouping() {
        assertThrows(ClientValidationException.class,
                () -> service.getBusinessTrends(LocalDate.now(), LocalDate.now(), "QUARTER"));
    }

    @Test
    void rejectsInvalidDateRange() {
        assertThrows(ClientValidationException.class,
                () -> service.getBusinessTrends(
                        LocalDate.of(2026, 11, 2),
                        LocalDate.of(2026, 11, 1), "DAY"));
    }
}
