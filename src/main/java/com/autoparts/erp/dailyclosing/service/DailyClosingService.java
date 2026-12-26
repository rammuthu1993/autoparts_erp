
package com.autoparts.erp.dailyclosing.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.dailyclosing.dto.DailyClosingResponse;

import com.autoparts.erp.dailyclosing.dto.DailyClosingPreviewResponse;
public interface DailyClosingService {

    DailyClosingResponse closeBusinessDate(
        LocalDate businessDate,
        String notes
    );

    default DailyClosingResponse closeBusinessDate(
        LocalDate businessDate,
        String notes,
        BigDecimal accountActualBalance,
        String accountReconciliationNotes
    ) {
        return closeBusinessDate(businessDate, notes);
    }

    DailyClosingResponse findByBusinessDate(
        LocalDate businessDate
    );

    DailyClosingResponse findByUuid(UUID uuid);

    PageResponse<DailyClosingResponse> findPaged(
        int page,
        int size,
        LocalDate fromDate,
        LocalDate toDate,
        String sortBy,
        String sortDir
    );

    DailyClosingPreviewResponse previewBusinessDate(LocalDate businessDate);

    default DailyClosingPreviewResponse previewBusinessDate(
        LocalDate businessDate,
        BigDecimal accountActualBalance,
        String accountReconciliationNotes
    ) {
        return previewBusinessDate(businessDate);
    }
}
