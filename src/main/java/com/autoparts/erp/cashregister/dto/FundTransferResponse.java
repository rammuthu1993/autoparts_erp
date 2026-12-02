package com.autoparts.erp.cashregister.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.FundType;

public record FundTransferResponse(
    UUID transferReference,
    FundType fromFundType,
    FundType toFundType,
    BigDecimal amount,
    String referenceNumber,
    String description,
    CashMovementResponse outMovement,
    CashMovementResponse inMovement
) {}
