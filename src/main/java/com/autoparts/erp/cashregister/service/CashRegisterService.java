package com.autoparts.erp.cashregister.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.autoparts.erp.cashregister.dto.CashMovementResponse;
import com.autoparts.erp.cashregister.dto.CashRegisterResponse;
import com.autoparts.erp.cashregister.dto.CashSessionResponse;
import com.autoparts.erp.cashregister.dto.CloseCashSessionRequest;
import com.autoparts.erp.cashregister.dto.CreateCashMovementRequest;
import com.autoparts.erp.cashregister.dto.CreateCashRegisterRequest;
import com.autoparts.erp.cashregister.dto.FundTransferRequest;
import com.autoparts.erp.cashregister.dto.FundTransferResponse;
import com.autoparts.erp.cashregister.dto.OpenCashSessionRequest;
import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.common.dto.PageResponse;

import java.time.LocalDate;
public interface CashRegisterService {

    CashRegisterResponse createRegister(CreateCashRegisterRequest request);

    List<CashRegisterResponse> findAllRegisters();

    CashSessionResponse openSession(
        UUID registerUuid,
        OpenCashSessionRequest request
    );

    CashSessionResponse closeSession(
        UUID sessionUuid,
        CloseCashSessionRequest request
    );

    Optional<CashSessionResponse> findLatestSession(UUID registerUuid);

    Optional<CashSessionResponse> findLatestSession(UUID registerUuid, FundType fundType);

    CashMovementResponse createMovement(
        UUID sessionUuid,
        CreateCashMovementRequest request
    );

    FundTransferResponse transferFunds(FundTransferRequest request);

    List<CashMovementResponse> findMovements(UUID sessionUuid);

    PageResponse<CashMovementResponse> findMovementsPaged(
        UUID sessionUuid,
        int page,
        int size,
        String sortBy,
        String sortDir
    );

    default PageResponse<CashMovementResponse> findMovementsPaged(
        UUID sessionUuid,
        LocalDate fromDate,
        LocalDate toDate,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        return findMovementsPaged(sessionUuid, page, size, sortBy, sortDir);
    }

    default void recordTransactionMovement(
        CashMovementType movementType,
        CashMovementSourceType sourceType,
        UUID sourceUuid,
        BigDecimal amount,
        String description
    ) {
        recordTransactionMovement(FundType.PETTY_CASH, movementType, sourceType, sourceUuid, amount, description);
    }

    void recordTransactionMovement(
        FundType fundType,
        CashMovementType movementType,
        CashMovementSourceType sourceType,
        UUID sourceUuid,
        BigDecimal amount,
        String description
    );

    default PageResponse<CashMovementResponse> findAllMovementsPaged(
        UUID sessionUuid,
        FundType fundType,
        LocalDate fromDate,
        LocalDate toDate,
        String movementType,
        Long categoryId,
        String referenceNumber,
        String reversalStatus,
        int page,
        int size,
        String sortBy,
        String sortDir
    ) {
        return PageResponse.of(List.of(), 0, size, 0L);
    }

    default PageResponse<CashSessionResponse> findSessionsPaged(
        UUID registerUuid,
        String status,
        LocalDate fromDate,
        LocalDate toDate,
        int page,
        int size
    ) {
        return findSessionsPaged(registerUuid, null, status, fromDate, toDate, page, size);
    }

    PageResponse<CashSessionResponse> findSessionsPaged(
        UUID registerUuid,
        FundType fundType,
        String status,
        LocalDate fromDate,
        LocalDate toDate,
        int page,
        int size
    );

    Optional<CashSessionResponse> findMyActiveSession();

    List<CashSessionResponse> findActiveSessions();
}