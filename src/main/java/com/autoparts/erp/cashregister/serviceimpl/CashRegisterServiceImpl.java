
package com.autoparts.erp.cashregister.serviceimpl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.auth.security.annotation.AdminOnly;
import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.auth.security.annotation.SalesAccess;
import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.common.exception.ClientValidationException;
import com.autoparts.erp.common.util.PaginationUtils;
import com.autoparts.erp.cashregister.dto.*;
import com.autoparts.erp.cashregister.enums.*;
import com.autoparts.erp.cashregister.model.*;
import com.autoparts.erp.cashregister.repository.CashRegisterRepository;
import com.autoparts.erp.cashregister.service.CashRegisterService;

import java.util.Optional;
@Service
@Transactional(readOnly = true)
public class CashRegisterServiceImpl implements CashRegisterService {

    private static final Logger logger =
            LoggerFactory.getLogger(CashRegisterServiceImpl.class);

    private static final int MONEY_SCALE = 2;

    private final CurrentUserService currentUserService;
    private final CashRegisterRepository cashRegisterRepository;
    private final AuditLogService auditLogService;

    public CashRegisterServiceImpl(
            CurrentUserService currentUserService,
            CashRegisterRepository cashRegisterRepository,
            AuditLogService auditLogService
    ) {
        this.currentUserService = currentUserService;
        this.cashRegisterRepository = cashRegisterRepository;
        this.auditLogService = auditLogService;
    }

    // ---------------------------------------------------------
    // CREATE CASH REGISTER
    // ADMIN ONLY
    // ---------------------------------------------------------

    @Override
    @Transactional
    @AdminOnly
    @RequiresPermission("CASH_REGISTER.CREATE")
    public CashRegisterResponse createRegister(
            CreateCashRegisterRequest request
    ) {

        cashRegisterRepository.lockRegisterSetup();
        if (cashRegisterRepository.countActiveRegisters() > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This shop already has an active cash register. Reuse the existing register for each cashier shift."
            );
        }

        CashRegister register = new CashRegister(
                null,
                UUID.randomUUID(),
                request.registerCode().trim().toUpperCase(),
                request.name().trim(),
                clean(request.description()),
                true,
                null,
                null
        );

        try {

            CashRegister saved =
                    cashRegisterRepository.createRegister(register);

            Map<String, Object> auditData = new HashMap<>();

            auditData.put("registerUuid", saved.uuid().toString());
            auditData.put("registerCode", saved.registerCode());
            auditData.put("name", saved.name());
            auditData.put("active", saved.active());

            auditLogService.log(
                    "CREATE",
                    "CASH_REGISTER",
                    saved.uuid().toString(),
                    "Cash register created",
                    null,
                    auditData
            );

            return toRegisterResponse(saved);

        } catch (DuplicateKeyException ex) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Register code already exists"
            );
        }
    }

    // ---------------------------------------------------------
    // FIND ALL CASH REGISTERS
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public List<CashRegisterResponse> findAllRegisters() {

        return cashRegisterRepository.findAllRegisters()
                .stream()
                .map(this::toRegisterResponse)
                .toList();
    }

    // ---------------------------------------------------------
    // OPEN CASH REGISTER SESSION
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @Transactional
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.OPEN")
    public CashSessionResponse openSession(
            UUID registerUuid,
            OpenCashSessionRequest request
    ) {

        CashRegister register = cashRegisterRepository
                .findRegisterByUuid(registerUuid)
                .orElseThrow(() ->
                        notFound("Cash register not found")
                );

        if (!register.active()) {
            throw badRequest("Cash register is inactive");
        }

        if (request.openingBalance() == null ||
                request.openingBalance().compareTo(BigDecimal.ZERO) < 0) {

            throw badRequest("Invalid opening balance");
        }

        FundType fundType = request.fundType() != null ? request.fundType() : FundType.PETTY_CASH;

        if (cashRegisterRepository
                .findOpenSessionForUpdate(registerUuid, fundType)
                .isPresent()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An open " + fundLabel(fundType) + " session already exists for this register"
            );
        }

        CashRegisterSession session;

        try {

            session = cashRegisterRepository.openSession(
                    UUID.randomUUID(),
                    register.id(),
                    currentUserService.getCurrentUserId(),
                    money(request.openingBalance()),
                    fundType
            );
            if (request.openingNotes() != null && !request.openingNotes().isBlank()) {
                cashRegisterRepository.updateSessionOpeningNotes(session.id(), request.openingNotes().trim());
            }

        } catch (DuplicateKeyException ex) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An open " + fundLabel(fundType) + " session already exists for this register"
            );
        }

        // Audit opening session.
        auditLogService.log(
                "CREATE",
                "CASH_REGISTER_SESSION",
                session.uuid().toString(),
                "Cash register session opened (" + fundType.name() + ")",
                null,
                Map.of(
                        "sessionUuid", session.uuid().toString(),
                        "registerUuid", registerUuid.toString(),
                        "registerCode", register.registerCode(),
                        "fundType", fundType.name(),
                        "openingBalance", money(request.openingBalance()),
                        "status", session.status().name()
                )
        );

        return findLatestSessionForSession(session.uuid());
    }

    // ---------------------------------------------------------
    // CLOSE CASH REGISTER SESSION
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @Transactional
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.CLOSE")
    public CashSessionResponse closeSession(
            UUID sessionUuid,
            CloseCashSessionRequest request
    ) {

        CashRegisterSession session = cashRegisterRepository
                .findSessionByUuidForUpdate(sessionUuid)
                .orElseThrow(() ->
                        notFound("Cash session not found")
                );

        if (session.status() != CashSessionStatus.OPEN) {
            throw badRequest("Cash session is already closed");
        }

        boolean useDenoms = session.fundType() == FundType.PETTY_CASH && Boolean.TRUE.equals(request.useDenominations());
        int d500 = request.denomination500() != null ? request.denomination500() : 0;
        int d200 = request.denomination200() != null ? request.denomination200() : 0;
        int d100 = request.denomination100() != null ? request.denomination100() : 0;
        int d50 = request.denomination50() != null ? request.denomination50() : 0;
        int d20 = request.denomination20() != null ? request.denomination20() : 0;
        int d10 = request.denomination10() != null ? request.denomination10() : 0;
        BigDecimal coins = request.coinsAmount() != null ? money(request.coinsAmount()) : BigDecimal.ZERO.setScale(MONEY_SCALE, RoundingMode.HALF_UP);

        BigDecimal resolvedActual = useDenoms
                ? money(
                    BigDecimal.valueOf(d500 * 500L + d200 * 200L + d100 * 100L + d50 * 50L + d20 * 20L + d10 * 10L)
                        .add(coins)
                  )
                : (request.actualClosingBalance() != null ? money(request.actualClosingBalance()) : null);

        if (resolvedActual == null) {
            throw badRequest("Actual closing balance is required");
        }

        BigDecimal cashIn = cashRegisterRepository.calculateTotalByType(
                session.id(),
                CashMovementType.IN.name()
        );

        BigDecimal cashOut = cashRegisterRepository.calculateTotalByType(
                session.id(),
                CashMovementType.OUT.name()
        );

        BigDecimal expected = money(
                session.openingBalance()
                        .add(cashIn)
                        .subtract(cashOut)
        );

        BigDecimal actual = resolvedActual;

        if (actual.compareTo(BigDecimal.ZERO) < 0) {
            throw badRequest("Closing balance cannot be negative");
        }

        BigDecimal difference = money(actual.subtract(expected));
        String diffReason = request.differenceReason() != null && !request.differenceReason().isBlank()
                ? request.differenceReason().trim()
                : null;
        if (difference.compareTo(BigDecimal.ZERO) != 0 && diffReason == null) {
            throw badRequest("Difference explanation is required when actual cash differs from expected cash");
        }

        boolean closed = cashRegisterRepository.closeSession(
                session.id(),
                currentUserService.getCurrentUserId(),
                expected,
                actual,
                difference
        );

        if (!closed) {
            throw badRequest("Unable to close cash session");
        }

        cashRegisterRepository.updateSessionClosingMetadata(
                session.id(), d500, d200, d100, d50, d20, d10, coins, useDenoms, diffReason
        );

        // Audit closing session.
        auditLogService.log(
                "UPDATE",
                "CASH_REGISTER_SESSION",
                session.uuid().toString(),
                "Cash register session closed",
                Map.of(
                        "status", session.status().name(),
                        "openingBalance", session.openingBalance()
                ),
                Map.of(
                        "status", CashSessionStatus.CLOSED.name(),
                        "expectedClosingBalance", expected,
                        "actualClosingBalance", actual,
                        "differenceAmount", difference,
                        "cashIn", money(cashIn),
                        "cashOut", money(cashOut)
                )
        );

        return findLatestSessionForSession(sessionUuid);
    }

    // ---------------------------------------------------------
    // FIND LATEST SESSION
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public Optional<CashSessionResponse> findLatestSession(UUID registerUuid) {
        return cashRegisterRepository.findLatestSession(registerUuid)
                .map(this::toSessionResponse);
    }

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public Optional<CashSessionResponse> findLatestSession(UUID registerUuid, FundType fundType) {
        return cashRegisterRepository.findLatestSession(registerUuid, fundType)
                .map(this::toSessionResponse);
    }

    // ---------------------------------------------------------
    // CREATE MANUAL CASH MOVEMENT
    // ADMIN / MANAGER ONLY
    // ---------------------------------------------------------

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("CASH_REGISTER.OPEN")
    public CashMovementResponse createMovement(
            UUID sessionUuid,
            CreateCashMovementRequest request
    ) {

        CashRegisterSession session = cashRegisterRepository
                .findSessionByUuidForUpdate(sessionUuid)
                .orElseThrow(() ->
                        notFound("Cash session not found")
                );

        if (session.status() != CashSessionStatus.OPEN) {
            throw badRequest("Cannot add movement to a closed session");
        }

        if (request.amount() == null ||
                request.amount().compareTo(BigDecimal.ZERO) <= 0) {

            throw badRequest(
                    "Movement amount must be greater than zero"
            );
        }

        if (request.movementType() == null ||
                request.sourceType() == null) {

            throw badRequest(
                    "Movement type and source type are required"
            );
        }

        if (request.sourceType() == CashMovementSourceType.MANUAL &&
                request.sourceUuid() != null) {

            throw badRequest(
                    "Manual movement cannot have a source UUID"
            );
        }

        if (request.sourceType() != CashMovementSourceType.MANUAL &&
                request.sourceUuid() == null) {

            throw badRequest(
                    "Source UUID is required for transaction movements"
            );
        }

        if (request.sourceType() != CashMovementSourceType.MANUAL &&
                request.sourceType() != CashMovementSourceType.ADJUSTMENT &&
                cashRegisterRepository.existsMovement(
                        request.sourceType().name(),
                        request.sourceUuid()
                )) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This transaction has already been posted to Cash Register"
            );
        }

        BigDecimal amount = money(request.amount());
        if (request.movementType() == CashMovementType.OUT) {
            BigDecimal available = calculateExpectedBalance(session);
            if (available.compareTo(amount) < 0) {
                throw badRequest("Insufficient " + fundLabel(session.fundType()) + " balance. Available: ₹" + available);
            }
        }

        CashRegisterMovement movement = new CashRegisterMovement(
                null,
                UUID.randomUUID(),
                session.id(),
                session.fundType(),
                request.movementType(),
                request.sourceType(),
                request.sourceUuid(),
                null,
                clean(request.referenceNumber()),
                amount,
                clean(request.description()),
                currentUserService.getCurrentUserId(),
                null
        );

        try {

            CashRegisterMovement saved =
                    cashRegisterRepository.createMovement(movement);

            // Audit manual cash IN/OUT.
            Map<String, Object> auditData = new HashMap<>();

            auditData.put("movementUuid", saved.uuid().toString());
            auditData.put("sessionUuid", session.uuid().toString());
            auditData.put("movementType", saved.movementType().name());
            auditData.put("sourceType", saved.sourceType().name());
            auditData.put("amount", saved.amount());
            auditData.put("description", saved.description());

            auditLogService.log(
                    "ADJUST",
                    "CASH_REGISTER_MOVEMENT",
                    saved.uuid().toString(),
                    "Manual cash register movement recorded",
                    null,
                    auditData
            );

            return toMovementResponse(saved);

        } catch (DuplicateKeyException ex) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Duplicate cash movement"
            );
        }
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("CASH_REGISTER.OPEN")
    public FundTransferResponse transferFunds(FundTransferRequest request) {
        if (request.fromFundType() == null || request.toFundType() == null) {
            throw badRequest("Source and destination fund types are required");
        }
        if (request.fromFundType() == request.toFundType()) {
            throw badRequest("Source and destination fund types must be different");
        }
        if (request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw badRequest("Transfer amount must be greater than zero");
        }

        BigDecimal transferAmount = money(request.amount());
        UUID idempotencySource = request.idempotencyKey();
        if (idempotencySource != null && cashRegisterRepository.existsMovementForDirection(
                CashMovementSourceType.FUND_TRANSFER.name(),
                idempotencySource,
                CashMovementType.OUT.name()
        )) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate fund transfer request");
        }

        // Lock both fund sessions in deterministic enum order to prevent deadlocks.
        FundType first = request.fromFundType().ordinal() < request.toFundType().ordinal()
                ? request.fromFundType()
                : request.toFundType();
        FundType second = first == request.fromFundType() ? request.toFundType() : request.fromFundType();

        CashRegisterSession firstSession = cashRegisterRepository.findOpenSessionByFundTypeForUpdate(first)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Open " + fundLabel(first) + " session is required before transferring funds."
                ));
        CashRegisterSession secondSession = cashRegisterRepository.findOpenSessionByFundTypeForUpdate(second)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Open " + fundLabel(second) + " session is required before transferring funds."
                ));

        CashRegisterSession sourceSession = first == request.fromFundType() ? firstSession : secondSession;
        CashRegisterSession destSession = first == request.toFundType() ? firstSession : secondSession;

        BigDecimal sourceBalance = calculateExpectedBalance(sourceSession);
        if (sourceBalance.compareTo(transferAmount) < 0) {
            throw badRequest("Insufficient " + fundLabel(request.fromFundType()) + " balance. Available: ₹" + sourceBalance);
        }

        UUID transferRef = UUID.randomUUID();
        UUID sourceUuid = idempotencySource != null ? idempotencySource : transferRef;
        String refNo = clean(request.referenceNumber());
        String desc = clean(request.description());
        String outDesc = desc != null
                ? "Transfer to " + fundLabel(request.toFundType()) + ": " + desc
                : "Transfer to " + fundLabel(request.toFundType());
        String inDesc = desc != null
                ? "Transfer from " + fundLabel(request.fromFundType()) + ": " + desc
                : "Transfer from " + fundLabel(request.fromFundType());
        Long userId = currentUserService.getCurrentUserId();

        CashRegisterMovement outSaved = cashRegisterRepository.createMovement(new CashRegisterMovement(
                null, UUID.randomUUID(), sourceSession.id(), request.fromFundType(),
                CashMovementType.OUT, CashMovementSourceType.FUND_TRANSFER,
                sourceUuid, transferRef, refNo, transferAmount, outDesc, userId, null
        ));
        CashRegisterMovement inSaved = cashRegisterRepository.createMovement(new CashRegisterMovement(
                null, UUID.randomUUID(), destSession.id(), request.toFundType(),
                CashMovementType.IN, CashMovementSourceType.FUND_TRANSFER,
                sourceUuid, transferRef, refNo, transferAmount, inDesc, userId, null
        ));

        auditLogService.log(
                "TRANSFER",
                "FUND_TRANSFER",
                transferRef.toString(),
                "Fund transfer from " + request.fromFundType().name() + " to " + request.toFundType().name(),
                null,
                Map.of(
                        "transferReference", transferRef.toString(),
                        "fromFundType", request.fromFundType().name(),
                        "toFundType", request.toFundType().name(),
                        "amount", transferAmount,
                        "referenceNumber", refNo != null ? refNo : ""
                )
        );

        return new FundTransferResponse(
                transferRef,
                request.fromFundType(),
                request.toFundType(),
                transferAmount,
                refNo,
                desc,
                toMovementResponse(outSaved),
                toMovementResponse(inSaved)
        );
    }

    // ---------------------------------------------------------
    // FIND CASH MOVEMENTS
    // ADMIN / MANAGER / CASHIER
    // ---------------------------------------------------------

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public List<CashMovementResponse> findMovements(UUID sessionUuid) {

        CashRegisterSession session = cashRegisterRepository
                .findSessionByUuid(sessionUuid)
                .orElseThrow(() ->
                        notFound("Cash session not found")
                );

        return cashRegisterRepository.findMovements(session.id())
                .stream()
                .map(this::toMovementResponse)
                .toList();
    }

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public PageResponse<CashMovementResponse> findMovementsPaged(
            UUID sessionUuid,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        return findMovementsPaged(sessionUuid, null, null, page, size, sortBy, sortDir);
    }

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public PageResponse<CashMovementResponse> findMovementsPaged(
            UUID sessionUuid,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        CashRegisterSession session = cashRegisterRepository
                .findSessionByUuid(sessionUuid)
                .orElseThrow(() ->
                        notFound("Cash session not found")
                );

        int safePage = Math.max(page, 0);
        int safeSize = (size <= 0) ? 20 : Math.min(size, 100);
        int offset = PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<CashMovementResponse> content = cashRegisterRepository
                .findMovementsPaged(session.id(), fromDate, toDate, offset, safeSize, sortBy, sortDir)
                .stream()
                .map(this::toMovementResponse)
                .toList();

        long total = cashRegisterRepository.countMovements(session.id(), fromDate, toDate);

        return PageResponse.of(content, safePage, safeSize, total);
    }

    // ---------------------------------------------------------
    // FIND LATEST SESSION AFTER CLOSING
    // ---------------------------------------------------------

    private CashSessionResponse findLatestSessionForSession(UUID uuid) {

        CashRegisterSession session = cashRegisterRepository
                .findSessionByUuid(uuid)
                .orElseThrow(() ->
                        notFound("Cash session not found")
                );

        return toSessionResponse(session);
    }

    // ---------------------------------------------------------
    // BUILD SESSION RESPONSE
    // ---------------------------------------------------------

    private CashSessionResponse toSessionResponse(
            CashRegisterSession session
    ) {

        BigDecimal cashIn = cashRegisterRepository.calculateTotalByType(
                session.id(),
                CashMovementType.IN.name()
        );

        BigDecimal cashOut = cashRegisterRepository.calculateTotalByType(
                session.id(),
                CashMovementType.OUT.name()
        );

        BigDecimal expected = session.expectedClosingBalance();

        if (expected == null) {

            expected = money(
                    session.openingBalance()
                            .add(cashIn)
                            .subtract(cashOut)
            );
        }

        FundType fundType = session.fundType() != null ? session.fundType() : FundType.PETTY_CASH;

        return new CashSessionResponse(
                session.uuid(),
                null,
                session.registerName(),
                fundType,
                session.openingBalance(),
                money(cashIn),
                money(cashOut),
                expected,
                session.actualClosingBalance(),
                session.differenceAmount(),
                session.status(),
                session.openedAt(),
                session.closedAt(),
                session.openedByUsername(),
                session.closedByUsername(),
                session.openingNotes(),
                session.differenceReason()
        );
    }

    // ---------------------------------------------------------
    // BUILD REGISTER RESPONSE
    // ---------------------------------------------------------

    private CashRegisterResponse toRegisterResponse(
            CashRegister register
    ) {

        return new CashRegisterResponse(
                register.uuid(),
                register.registerCode(),
                register.name(),
                register.description(),
                register.active(),
                register.createdAt()
        );
    }

    // ---------------------------------------------------------
    // BUILD MOVEMENT RESPONSE
    // ---------------------------------------------------------

    private CashMovementResponse toMovementResponse(
            CashRegisterMovement movement
    ) {

        return new CashMovementResponse(
                movement.uuid(),
                movement.fundType() != null ? movement.fundType() : FundType.PETTY_CASH,
                movement.movementType(),
                movement.sourceType(),
                movement.sourceUuid(),
                movement.transferReference(),
                movement.referenceNumber(),
                movement.amount(),
                movement.description(),
                movement.createdAt()
        );
    }

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public PageResponse<CashMovementResponse> findAllMovementsPaged(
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
        Long sessionId = null;
        if (sessionUuid != null) {
            CashRegisterSession session = cashRegisterRepository
                    .findSessionByUuid(sessionUuid)
                    .orElseThrow(() -> notFound("Cash session not found"));
            sessionId = session.id();
        }

        int safePage = Math.max(page, 0);
        int safeSize = (size <= 0) ? 20 : Math.min(size, 100);
        int offset = PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<CashMovementResponse> content = cashRegisterRepository
                .findAllMovementsPaged(sessionId, fundType, fromDate, toDate, movementType, categoryId, referenceNumber, reversalStatus, offset, safeSize, sortBy, sortDir)
                .stream()
                .map(this::toMovementResponse)
                .toList();

        long total = cashRegisterRepository.countAllMovements(sessionId, fundType, fromDate, toDate, movementType, categoryId, referenceNumber, reversalStatus);

        return PageResponse.of(content, safePage, safeSize, total);
    }

    // ---------------------------------------------------------
    // MONEY ROUNDING
    // ---------------------------------------------------------

    private BigDecimal money(BigDecimal amount) {

        return amount.setScale(
                MONEY_SCALE,
                RoundingMode.HALF_UP
        );
    }

    // ---------------------------------------------------------
    // CLEAN STRING
    // ---------------------------------------------------------

    private String clean(String value) {

        return value == null || value.isBlank()
                ? null
                : value.trim();
    }

    // ---------------------------------------------------------
    // NOT FOUND EXCEPTION
    // ---------------------------------------------------------

    private ResponseStatusException notFound(String message) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                message
        );
    }

    // ---------------------------------------------------------
    // BAD REQUEST EXCEPTION
    // ---------------------------------------------------------

    private ResponseStatusException badRequest(String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    // ---------------------------------------------------------
    // AUTOMATIC TRANSACTION MOVEMENT
    // ADMIN / MANAGER / CASHIER
    //
    // Used internally by Sales and Refund workflows.
    // Do not restrict this to ADMIN/MANAGER.
    // ---------------------------------------------------------

    @Override
    @Transactional
    @SalesAccess
    public void recordTransactionMovement(
            FundType fundType,
            CashMovementType movementType,
            CashMovementSourceType sourceType,
            UUID sourceUuid,
            BigDecimal amount,
            String description
    ) {

        // 1. Validate input.
        if (movementType == null ||
                sourceType == null ||
                sourceUuid == null) {

            throw new ClientValidationException(
                    "Movement type, source type and source UUID are required"
            );
        }

        if (amount == null ||
                amount.compareTo(BigDecimal.ZERO) <= 0) {

            throw new ClientValidationException(
                    "Cash movement amount must be greater than zero"
            );
        }

        if (sourceType == CashMovementSourceType.MANUAL) {

            throw new ClientValidationException(
                    "MANUAL movements must use the manual cash movement workflow"
            );
        }

        FundType targetFund = fundType != null ? fundType : FundType.PETTY_CASH;
        BigDecimal movementAmount = amount.setScale(
                MONEY_SCALE,
                RoundingMode.HALF_UP
        );

        // 2. Get authenticated user.
        Long userId = currentUserService.getCurrentUserId();

        // 3. Find and lock the open session for the requested fund.
        CashRegisterSession session = cashRegisterRepository
                .findOpenSessionForUserUpdate(userId, targetFund)
                .or(() -> cashRegisterRepository.findOpenSessionByFundTypeForUpdate(targetFund))
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "No open " + fundLabel(targetFund) + " session found. Please open a " + fundLabel(targetFund) + " session first."
                        )
                );

        // 4. Check duplicate transaction.
        boolean alreadyRecorded = cashRegisterRepository
                .findMovementBySource(
                        sourceType.name(),
                        sourceUuid
                )
                .isPresent();

        if (alreadyRecorded) {

            logger.info(
                    "Cash movement already recorded. Source: {}, UUID: {}",
                    sourceType,
                    sourceUuid
            );

            return;
        }

        // 5. Validate sufficient fund balance for non-reversal OUT movements.
        if (movementType == CashMovementType.OUT && sourceType != CashMovementSourceType.ADJUSTMENT) {
            BigDecimal available = calculateExpectedBalance(session);
            if (available.compareTo(movementAmount) < 0) {
                throw badRequest("Insufficient " + fundLabel(targetFund) + " balance. Available: ₹" + available);
            }
        }

        // 6. Create cash movement.
        CashRegisterMovement movement = new CashRegisterMovement(
                null,
                UUID.randomUUID(),
                session.id(),
                targetFund,
                movementType,
                sourceType,
                sourceUuid,
                null,
                null,
                movementAmount,
                description,
                userId,
                null
        );

        // 7. Save movement.
        cashRegisterRepository.createMovement(movement);

        logger.info(
                "Cash movement recorded. Session ID: {}, Fund: {}, Type: {}, Source: {}, Amount: {}",
                session.id(),
                targetFund,
                movementType,
                sourceType,
                movementAmount
        );
    }

    private BigDecimal calculateExpectedBalance(CashRegisterSession session) {
        BigDecimal in = cashRegisterRepository.calculateTotalByType(session.id(), CashMovementType.IN.name());
        BigDecimal out = cashRegisterRepository.calculateTotalByType(session.id(), CashMovementType.OUT.name());
        return money(session.openingBalance().add(in).subtract(out));
    }

    private String fundLabel(FundType fundType) {
        return fundType == FundType.ACCOUNT ? "Account" : "Petty Cash";
    }

    @Override
    @RequiresPermission("CASH_REGISTER.VIEW")
    public PageResponse<CashSessionResponse> findSessionsPaged(
            UUID registerUuid,
            FundType fundType,
            String status,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        int offset = PaginationUtils.calculateOffsetForNormalized(safePage, safeSize);

        List<CashSessionResponse> content = cashRegisterRepository.findSessionsPaged(
                registerUuid, fundType, status, fromDate, toDate, offset, safeSize
        ).stream().map(this::toSessionResponse).toList();

        long total = cashRegisterRepository.countSessionsPaged(registerUuid, fundType, status, fromDate, toDate);
        return PageResponse.of(content, safePage, safeSize, total);
    }

    @Override
    @RequiresPermission("CASH_REGISTER.VIEW")
    public Optional<CashSessionResponse> findMyActiveSession() {
        Long userId = currentUserService.getCurrentUserId();
        return cashRegisterRepository.findOpenSessionForUser(userId).map(this::toSessionResponse);
    }

    @Override
    @RequiresPermission("CASH_REGISTER.VIEW")
    public List<CashSessionResponse> findActiveSessions() {
        return cashRegisterRepository.findAllOpenSessions()
                .stream()
                .map(this::toSessionResponse)
                .toList();
    }
}
