package com.autoparts.erp.finance.debt.service;

import com.autoparts.erp.cashregister.enums.CashMovementSourceType;
import com.autoparts.erp.cashregister.enums.CashMovementType;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.service.CashRegisterService;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.CreateDebtRequest;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtSummary;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.UpdateDebtRequest;
import com.autoparts.erp.finance.debt.repository.PersonalDebtRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class PersonalDebtService {

    private static final Set<String> VALID_STATUSES = Set.of("NOT_RECEIVED", "RECEIVED");
    private static final Set<String> VALID_FUND_TYPES = Set.of("NONE", "PETTY_CASH", "ACCOUNT");

    private final PersonalDebtRepository repository;
    private final CashRegisterService cashRegisterService;

    public PersonalDebtService(PersonalDebtRepository repository, CashRegisterService cashRegisterService) {
        this.repository = repository;
        this.cashRegisterService = cashRegisterService;
    }

    public PageResponse<DebtResponse> listPaged(String status, String search, int page, int size) {
        return repository.listPaged(status, search, page, size);
    }

    public DebtSummary getSummary() {
        return repository.getSummary();
    }

    @Transactional
    public DebtResponse create(CreateDebtRequest req, String username) {
        Instant givenAt = req.givenAt() != null ? req.givenAt() : Instant.now();
        String fundType = resolveFundType(req.fundType());
        DebtResponse created = repository.create(req, givenAt, fundType, username);
        recordCashMovement(
                fundType,
                CashMovementType.OUT,
                CashMovementSourceType.PERSONAL_DEBT,
                created.amount(),
                "People Debt Given (" + created.referenceNumber() + "): " + created.personName()
        );
        return created;
    }

    @Transactional
    public DebtResponse update(UUID uuid, UpdateDebtRequest req) {
        DebtResponse existing = repository.findByUuid(uuid)
                .orElseThrow(() -> new IllegalArgumentException("Debt record not found."));
        Instant givenAt = req.givenAt() != null ? req.givenAt() : existing.givenAt();
        String newFundType = resolveFundType(req.fundType());
        DebtResponse updated = repository.update(uuid, req, givenAt, newFundType);

        if ("NOT_RECEIVED".equals(existing.status())) {
            String oldFundType = resolveFundType(existing.fundType());
            if (!oldFundType.equals(newFundType)) {
                recordCashMovement(
                        oldFundType,
                        CashMovementType.IN,
                        CashMovementSourceType.ADJUSTMENT,
                        existing.amount(),
                        "People Debt Reversed on Update (" + existing.referenceNumber() + "): " + existing.personName()
                );
                recordCashMovement(
                        newFundType,
                        CashMovementType.OUT,
                        CashMovementSourceType.PERSONAL_DEBT,
                        updated.amount(),
                        "People Debt Updated (" + updated.referenceNumber() + "): " + updated.personName()
                );
            } else {
                int cmp = updated.amount().compareTo(existing.amount());
                if (cmp > 0) {
                    recordCashMovement(
                            newFundType,
                            CashMovementType.OUT,
                            CashMovementSourceType.PERSONAL_DEBT,
                            updated.amount().subtract(existing.amount()),
                            "People Debt Increased (" + updated.referenceNumber() + "): " + updated.personName()
                    );
                } else if (cmp < 0) {
                    recordCashMovement(
                            newFundType,
                            CashMovementType.IN,
                            CashMovementSourceType.ADJUSTMENT,
                            existing.amount().subtract(updated.amount()),
                            "People Debt Reduced (" + updated.referenceNumber() + "): " + updated.personName()
                    );
                }
            }
        }
        return updated;
    }

    @Transactional
    public DebtResponse updateStatus(UUID uuid, String rawStatus, Instant rawReceivedAt) {
        DebtResponse existing = repository.findByUuid(uuid)
                .orElseThrow(() -> new IllegalArgumentException("Debt record not found."));
        String status = rawStatus == null ? "" : rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Status must be NOT_RECEIVED or RECEIVED.");
        }
        Instant receivedAt = "RECEIVED".equals(status)
                ? (rawReceivedAt != null ? rawReceivedAt : Instant.now())
                : null;
        DebtResponse updated = repository.updateStatus(uuid, status, receivedAt);

        if (!existing.status().equals(status)) {
            if ("RECEIVED".equals(status)) {
                recordCashMovement(
                        existing.fundType(),
                        CashMovementType.IN,
                        CashMovementSourceType.PERSONAL_DEBT,
                        existing.amount(),
                        "People Debt Received (" + existing.referenceNumber() + "): " + existing.personName()
                );
            } else {
                recordCashMovement(
                        existing.fundType(),
                        CashMovementType.OUT,
                        CashMovementSourceType.ADJUSTMENT,
                        existing.amount(),
                        "People Debt Reverted to Not Received (" + existing.referenceNumber() + "): " + existing.personName()
                );
            }
        }
        return updated;
    }

    @Transactional
    public boolean delete(UUID uuid) {
        DebtResponse existing = repository.findByUuid(uuid).orElse(null);
        if (existing == null) {
            return false;
        }
        int deleted = repository.delete(uuid);
        if (deleted > 0 && "NOT_RECEIVED".equals(existing.status())) {
            recordCashMovement(
                    existing.fundType(),
                    CashMovementType.IN,
                    CashMovementSourceType.ADJUSTMENT,
                    existing.amount(),
                    "People Debt Deleted (" + existing.referenceNumber() + "): " + existing.personName()
            );
        }
        return deleted > 0;
    }

    private String resolveFundType(String rawFundType) {
        if (rawFundType == null || rawFundType.isBlank()) {
            return "NONE";
        }
        String normalized = rawFundType.trim().toUpperCase(Locale.ROOT);
        if (!VALID_FUND_TYPES.contains(normalized)) {
            throw new IllegalArgumentException("Cash flow option must be NONE, PETTY_CASH, or ACCOUNT.");
        }
        return normalized;
    }

    private void recordCashMovement(
            String fundType,
            CashMovementType movementType,
            CashMovementSourceType sourceType,
            BigDecimal amount,
            String description
    ) {
        if (fundType == null || "NONE".equalsIgnoreCase(fundType) || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        FundType targetFund = FundType.valueOf(fundType.toUpperCase(Locale.ROOT));
        cashRegisterService.recordTransactionMovement(
                targetFund,
                movementType,
                sourceType,
                UUID.randomUUID(),
                amount,
                description
        );
    }
}
