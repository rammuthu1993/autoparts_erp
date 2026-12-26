
package com.autoparts.erp.dailyclosing.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.dailyclosing.dto.DailyClosingResponse;

import com.autoparts.erp.dailyclosing.dto.CashRegisterClosingResponse;
import com.autoparts.erp.dailyclosing.dto.DailyClosingSummary;
public interface DailyClosingRepository {

    boolean existsByBusinessDate(LocalDate businessDate);

    boolean hasOpenSessions(
        OffsetDateTime start,
        OffsetDateTime end
    );

    DailyClosingResponse createClosing(
        LocalDate businessDate,
        OffsetDateTime start,
        OffsetDateTime end,
        Long closedBy,
        String notes
    );

    default DailyClosingResponse createClosing(
        LocalDate businessDate,
        OffsetDateTime start,
        OffsetDateTime end,
        Long closedBy,
        String notes,
        BigDecimal accountActualBalance,
        String accountReconciliationNotes
    ) {
        return createClosing(businessDate, start, end, closedBy, notes);
    }

    Optional<DailyClosingResponse> findByBusinessDate(
        LocalDate businessDate
    );

    Optional<DailyClosingResponse> findByUuid(UUID uuid);

    List<DailyClosingResponse> findPaged(
        int offset,
        int limit,
        LocalDate fromDate,
        LocalDate toDate,
        String sortBy,
        String sortDir
    );

    long countPaged(
        LocalDate fromDate,
        LocalDate toDate
    );

    DailyClosingSummary previewSummary(
        LocalDate businessDate,
        OffsetDateTime start,
        OffsetDateTime end
    );

    List<CashRegisterClosingResponse> previewRegisterClosings(
        OffsetDateTime start,
        OffsetDateTime end
    );

    long countOpenSessions(OffsetDateTime end);

    default long countOpenSessionsByFund(OffsetDateTime end, FundType fundType) {
        return 0L;
    }
}
