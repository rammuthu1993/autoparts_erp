package com.autoparts.erp.dailyclosing.dto;

import java.time.LocalDate;
import java.util.List;

public record DailyClosingPreviewResponse(
    LocalDate businessDate,
    boolean alreadyClosed,
    boolean canClose,
    boolean hasOpenSessions,
    long openSessionCount,
    boolean hasOpenPettyCashSession,
    boolean hasOpenAccountSession,
    DailyClosingSummary summary,
    List<CashRegisterClosingResponse> cashRegisters,
    List<String> validationErrors,
    DailyClosingResponse savedClosing
) {
    public DailyClosingPreviewResponse(
        LocalDate businessDate,
        boolean alreadyClosed,
        boolean canClose,
        boolean hasOpenSessions,
        long openSessionCount,
        boolean hasOpenPettyCashSession,
        boolean hasOpenAccountSession,
        DailyClosingSummary summary,
        List<CashRegisterClosingResponse> cashRegisters,
        List<String> validationErrors
    ) {
        this(
            businessDate,
            alreadyClosed,
            canClose,
            hasOpenSessions,
            openSessionCount,
            hasOpenPettyCashSession,
            hasOpenAccountSession,
            summary,
            cashRegisters,
            validationErrors,
            null
        );
    }

    public DailyClosingPreviewResponse(
        LocalDate businessDate,
        boolean alreadyClosed,
        boolean canClose,
        boolean hasOpenSessions,
        long openSessionCount,
        DailyClosingSummary summary,
        List<CashRegisterClosingResponse> cashRegisters,
        List<String> validationErrors
    ) {
        this(
            businessDate,
            alreadyClosed,
            canClose,
            hasOpenSessions,
            openSessionCount,
            false,
            false,
            summary,
            cashRegisters,
            validationErrors
        );
    }
}
