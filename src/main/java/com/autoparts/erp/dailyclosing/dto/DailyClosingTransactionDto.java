package com.autoparts.erp.dailyclosing.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record DailyClosingTransactionDto(
        Instant timestamp,
        String transactionNumber,
        String transactionType,
        String referenceDocument,
        String paymentMethod,
        String cashAccount,
        BigDecimal amount,
        String username,
        String status
) {
}
