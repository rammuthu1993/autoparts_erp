
package com.autoparts.erp.dailyclosing.dto;

import com.autoparts.erp.cashregister.enums.FundType;
import java.math.BigDecimal;
import java.util.UUID;

public record CashRegisterClosingResponse(

    UUID sessionUuid,
    String registerName,
    FundType fundType,

    BigDecimal openingBalance,
    BigDecimal totalCashIn,
    BigDecimal totalCashOut,

    BigDecimal expectedClosingBalance,
    BigDecimal actualClosingBalance,
    BigDecimal differenceAmount

) {
    public CashRegisterClosingResponse(
        UUID sessionUuid,
        String registerName,
        BigDecimal openingBalance,
        BigDecimal totalCashIn,
        BigDecimal totalCashOut,
        BigDecimal expectedClosingBalance,
        BigDecimal actualClosingBalance,
        BigDecimal differenceAmount
    ) {
        this(
            sessionUuid,
            registerName,
            FundType.PETTY_CASH,
            openingBalance,
            totalCashIn,
            totalCashOut,
            expectedClosingBalance,
            actualClosingBalance,
            differenceAmount
        );
    }
}
