package com.autoparts.erp.cashregister.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.model.CashRegister;
import com.autoparts.erp.cashregister.model.CashRegisterMovement;
import com.autoparts.erp.cashregister.model.CashRegisterSession;

import java.time.LocalDate;
public interface CashRegisterRepository {

    void lockRegisterSetup();

    long countActiveRegisters();

    CashRegister createRegister(CashRegister register);

    Optional<CashRegister> findRegisterByUuid(UUID uuid);

    List<CashRegister> findAllRegisters();

    default Optional<CashRegisterSession> findOpenSessionForUpdate(UUID registerUuid) {
        return findOpenSessionForUpdate(registerUuid, FundType.PETTY_CASH);
    }

    Optional<CashRegisterSession> findOpenSessionForUpdate(UUID registerUuid, FundType fundType);

    default CashRegisterSession openSession(
        UUID sessionUuid,
        Long registerId,
        Long userId,
        BigDecimal openingBalance
    ) {
        return openSession(sessionUuid, registerId, userId, openingBalance, FundType.PETTY_CASH);
    }

    CashRegisterSession openSession(
        UUID sessionUuid,
        Long registerId,
        Long userId,
        BigDecimal openingBalance,
        FundType fundType
    );

    Optional<CashRegisterSession> findSessionByUuid(UUID sessionUuid);

    Optional<CashRegisterSession> findSessionByUuidForUpdate(UUID sessionUuid);

    boolean closeSession(
        Long sessionId,
        Long userId,
        BigDecimal expectedBalance,
        BigDecimal actualBalance,
        BigDecimal differenceAmount
    );

    CashRegisterMovement createMovement(CashRegisterMovement movement);

    boolean existsMovement(
        String sourceType,
        UUID sourceUuid
    );

    List<CashRegisterMovement> findMovements(Long sessionId);

    List<CashRegisterMovement> findMovementsPaged(
        Long sessionId,
        int offset,
        int limit,
        String sortBy,
        String sortDir
    );

    default List<CashRegisterMovement> findMovementsPaged(
        Long sessionId,
        LocalDate fromDate,
        LocalDate toDate,
        int offset,
        int limit,
        String sortBy,
        String sortDir
    ) {
        return findMovementsPaged(sessionId, offset, limit, sortBy, sortDir);
    }

    long countMovements(Long sessionId);

    default long countMovements(Long sessionId, LocalDate fromDate, LocalDate toDate) {
        return countMovements(sessionId);
    }

    BigDecimal calculateTotalByType(
        Long sessionId,
        String movementType
    );

    Optional<CashRegisterSession> findLatestSession(UUID registerUuid);

    Optional<CashRegisterSession> findLatestSession(UUID registerUuid, FundType fundType);

    default Optional<CashRegisterSession> findOpenSessionForUserUpdate(Long userId) {
        return findOpenSessionForUserUpdate(userId, FundType.PETTY_CASH);
    }

    Optional<CashRegisterSession> findOpenSessionForUserUpdate(Long userId, FundType fundType);

    Optional<CashRegisterSession> findOpenSessionByFundTypeForUpdate(FundType fundType);

    List<CashRegisterSession> findAllOpenSessions();

    boolean existsMovementForDirection(String sourceType, UUID sourceUuid, String movementType);

    Optional<CashRegisterMovement> findMovementBySource(
        String sourceType,
        UUID sourceUuid
    );

    void updateSessionOpeningNotes(Long sessionId, String openingNotes);

    void updateSessionClosingMetadata(
        Long sessionId,
        int d500, int d200, int d100, int d50, int d20, int d10,
        BigDecimal coinsAmount,
        boolean denominationsUsed,
        String differenceReason
    );

    default List<CashRegisterMovement> findAllMovementsPaged(
        Long sessionId,
        FundType fundType,
        LocalDate fromDate,
        LocalDate toDate,
        String movementType,
        Long categoryId,
        String referenceNumber,
        String reversalStatus,
        int offset,
        int limit,
        String sortBy,
        String sortDir
    ) {
        return List.of();
    }

    default long countAllMovements(
        Long sessionId,
        FundType fundType,
        LocalDate fromDate,
        LocalDate toDate,
        String movementType,
        Long categoryId,
        String referenceNumber,
        String reversalStatus
    ) {
        return 0L;
    }

    default List<CashRegisterSession> findSessionsPaged(
        UUID registerUuid,
        String status,
        LocalDate fromDate,
        LocalDate toDate,
        int offset,
        int limit
    ) {
        return findSessionsPaged(registerUuid, null, status, fromDate, toDate, offset, limit);
    }

    List<CashRegisterSession> findSessionsPaged(
        UUID registerUuid,
        FundType fundType,
        String status,
        LocalDate fromDate,
        LocalDate toDate,
        int offset,
        int limit
    );

    default long countSessionsPaged(
        UUID registerUuid,
        String status,
        LocalDate fromDate,
        LocalDate toDate
    ) {
        return countSessionsPaged(registerUuid, null, status, fromDate, toDate);
    }

    long countSessionsPaged(
        UUID registerUuid,
        FundType fundType,
        String status,
        LocalDate fromDate,
        LocalDate toDate
    );

    Optional<CashRegisterSession> findOpenSessionForUser(Long userId);
}