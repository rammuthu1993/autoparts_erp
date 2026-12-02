package com.autoparts.erp.customer.ledger.repository;

import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.customer.ledger.dto.CustomerLedgerEntry;
import com.autoparts.erp.customer.ledger.dto.CustomerLedgerSummary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerLedgerRepository {

    Optional<CustomerInfo> findCustomerByUuid(UUID customerUuid);

    BigDecimal getOpeningBalance(
            Long customerId,
            LocalDate fromDate
    );

    CustomerLedgerSummary getSummary(
            CustomerInfo customer,
            LocalDate fromDate,
            LocalDate toDate,
            BigDecimal openingBalance
    );

    List<CustomerLedgerEntry> findEntries(
            Long customerId,
            LocalDate fromDate,
            LocalDate toDate,
            BigDecimal openingBalance,
            int limit,
            int offset
    );

    default List<CustomerLedgerEntry> findEntries(
            Long customerId,
            LocalDate fromDate,
            LocalDate toDate,
            FundType fundType,
            BigDecimal openingBalance,
            int limit,
            int offset
    ) {
        return findEntries(customerId, fromDate, toDate, openingBalance, limit, offset);
    }

    long countEntries(
            Long customerId,
            LocalDate fromDate,
            LocalDate toDate
    );

    default long countEntries(
            Long customerId,
            LocalDate fromDate,
            LocalDate toDate,
            FundType fundType
    ) {
        return countEntries(customerId, fromDate, toDate);
    }

    record CustomerInfo(
            Long id,
            UUID uuid,
            String customerName
    ) {}
}