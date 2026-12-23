package com.autoparts.erp.finance.debt.service;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.CreateDebtRequest;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtSummary;
import com.autoparts.erp.finance.debt.repository.PersonalDebtRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class PersonalDebtService {

    private static final Set<String> VALID_STATUSES = Set.of("NOT_RECEIVED", "RECEIVED");

    private final PersonalDebtRepository repository;

    public PersonalDebtService(PersonalDebtRepository repository) {
        this.repository = repository;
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
        return repository.create(req, givenAt, username);
    }

    @Transactional
    public DebtResponse updateStatus(UUID uuid, String rawStatus, Instant rawReceivedAt) {
        repository.findByUuid(uuid)
                .orElseThrow(() -> new IllegalArgumentException("Debt record not found."));
        String status = rawStatus == null ? "" : rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Status must be NOT_RECEIVED or RECEIVED.");
        }
        Instant receivedAt = "RECEIVED".equals(status)
                ? (rawReceivedAt != null ? rawReceivedAt : Instant.now())
                : null;
        return repository.updateStatus(uuid, status, receivedAt);
    }

    @Transactional
    public boolean delete(UUID uuid) {
        return repository.delete(uuid) > 0;
    }
}
