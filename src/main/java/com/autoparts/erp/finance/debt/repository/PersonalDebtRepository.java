package com.autoparts.erp.finance.debt.repository;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.CreateDebtRequest;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtResponse;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.DebtSummary;
import com.autoparts.erp.finance.debt.dto.PersonalDebtDtos.UpdateDebtRequest;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PersonalDebtRepository {

    PageResponse<DebtResponse> listPaged(String status, String search, int page, int size);

    DebtSummary getSummary();

    Optional<DebtResponse> findByUuid(UUID uuid);

    DebtResponse create(CreateDebtRequest req, Instant givenAt, String fundType, String username);

    DebtResponse update(UUID uuid, UpdateDebtRequest req, Instant givenAt, String fundType);

    DebtResponse updateStatus(UUID uuid, String status, Instant receivedAt);

    int delete(UUID uuid);
}
