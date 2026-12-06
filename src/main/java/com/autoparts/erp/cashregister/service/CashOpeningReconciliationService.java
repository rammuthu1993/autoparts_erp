package com.autoparts.erp.cashregister.service;

import com.autoparts.erp.cashregister.dto.CashOpeningReconciliationResponse;
import com.autoparts.erp.cashregister.dto.CashReconciliationSettingsDto;
import com.autoparts.erp.cashregister.dto.OpeningReconciliationPreviewResponse;
import com.autoparts.erp.cashregister.dto.ReconciledOpenSessionRequest;
import com.autoparts.erp.cashregister.dto.ReconciledOpenSessionResponse;
import com.autoparts.erp.cashregister.dto.RejectOpeningReconciliationRequest;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.common.dto.PageResponse;

import java.time.LocalDate;
import java.util.UUID;

public interface CashOpeningReconciliationService {

    OpeningReconciliationPreviewResponse previewOpening(UUID registerUuid, FundType fundType, LocalDate businessDate);

    ReconciledOpenSessionResponse openSessionWithReconciliation(UUID registerUuid, ReconciledOpenSessionRequest request);

    PageResponse<CashOpeningReconciliationResponse> listReconciliations(String status, FundType fundType, int page, int size);

    CashOpeningReconciliationResponse approveReconciliation(UUID reconciliationUuid);

    CashOpeningReconciliationResponse rejectReconciliation(UUID reconciliationUuid, RejectOpeningReconciliationRequest request);

    CashReconciliationSettingsDto getSettings();

    CashReconciliationSettingsDto updateSettings(CashReconciliationSettingsDto request);
}
