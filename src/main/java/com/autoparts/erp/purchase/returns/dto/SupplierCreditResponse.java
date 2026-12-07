package com.autoparts.erp.purchase.returns.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record SupplierCreditResponse(
    UUID uuid,
    UUID purchaseReturnUuid,
    String creditNoteNumber,
    OffsetDateTime creditDate,
    BigDecimal amount,
    BigDecimal creditAmount,
    BigDecimal refundedAmount,
    BigDecimal appliedAmount,
    BigDecimal availableAmount,
    BigDecimal remainingAmount,
    String status,
    List<SupplierRefundResponse> refunds
) {
    public SupplierCreditResponse(
        UUID uuid,
        UUID purchaseReturnUuid,
        String creditNoteNumber,
        OffsetDateTime creditDate,
        BigDecimal amount,
        BigDecimal refundedAmount,
        BigDecimal appliedAmount,
        BigDecimal availableAmount
    ) {
        this(
            uuid,
            purchaseReturnUuid,
            creditNoteNumber,
            creditDate,
            amount,
            amount,
            refundedAmount,
            appliedAmount,
            availableAmount,
            availableAmount,
            availableAmount.compareTo(BigDecimal.ZERO) <= 0
                ? "SETTLED"
                : ((refundedAmount.compareTo(BigDecimal.ZERO) > 0 || appliedAmount.compareTo(BigDecimal.ZERO) > 0)
                    ? "PARTIALLY_USED"
                    : "OPEN"),
            List.of()
        );
    }
}
