package com.autoparts.erp.cashregister.serviceimpl;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.auth.security.annotation.AdminOnly;
import com.autoparts.erp.auth.security.annotation.AdminOrManager;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.auth.security.annotation.SalesAccess;
import com.autoparts.erp.auth.service.PermissionService;
import com.autoparts.erp.cashregister.dto.CashOpeningReconciliationResponse;
import com.autoparts.erp.cashregister.dto.CashReconciliationSettingsDto;
import com.autoparts.erp.cashregister.dto.CashSessionResponse;
import com.autoparts.erp.cashregister.dto.OpeningReconciliationPreviewResponse;
import com.autoparts.erp.cashregister.dto.ReconciledOpenSessionRequest;
import com.autoparts.erp.cashregister.dto.ReconciledOpenSessionResponse;
import com.autoparts.erp.cashregister.dto.RejectOpeningReconciliationRequest;
import com.autoparts.erp.cashregister.enums.FundType;
import com.autoparts.erp.cashregister.model.CashRegister;
import com.autoparts.erp.cashregister.model.CashRegisterSession;
import com.autoparts.erp.cashregister.repository.CashOpeningReconciliationRepository;
import com.autoparts.erp.cashregister.repository.CashRegisterRepository;
import com.autoparts.erp.cashregister.repositoryimpl.CashOpeningReconciliationRepositoryImpl;
import com.autoparts.erp.cashregister.service.CashOpeningReconciliationService;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.common.exception.ClientValidationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class CashOpeningReconciliationServiceImpl implements CashOpeningReconciliationService {

    private static final Set<String> VALID_REASONS = Set.of(
            "BUSINESS_EXPENSE_BEFORE_OPENING",
            "CASH_WITHDRAWN_BEFORE_OPENING",
            "HANDOVER_DISCREPANCY",
            "PREVIOUS_CLOSING_CORRECTION",
            "COUNTED_INCORRECTLY",
            "UNKNOWN",
            "OTHER"
    );

    private final CashOpeningReconciliationRepository reconciliationRepository;
    private final CashRegisterRepository cashRegisterRepository;
    private final CurrentUserService currentUserService;
    private final PermissionService permissionService;
    private final AuditLogService auditLogService;
    private final ZoneId businessZone;

    public CashOpeningReconciliationServiceImpl(
            CashOpeningReconciliationRepository reconciliationRepository,
            CashRegisterRepository cashRegisterRepository,
            CurrentUserService currentUserService,
            PermissionService permissionService,
            AuditLogService auditLogService,
            @Value("${app.business.time-zone:Asia/Kolkata}") String timeZone
    ) {
        this.reconciliationRepository = reconciliationRepository;
        this.cashRegisterRepository = cashRegisterRepository;
        this.currentUserService = currentUserService;
        this.permissionService = permissionService;
        this.auditLogService = auditLogService;
        this.businessZone = ZoneId.of(timeZone);
    }

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public OpeningReconciliationPreviewResponse previewOpening(UUID registerUuid, FundType fundType, LocalDate businessDate) {
        CashRegister register = cashRegisterRepository.findRegisterByUuid(registerUuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cash register not found"));
        FundType resolvedFund = fundType != null ? fundType : FundType.PETTY_CASH;
        LocalDate resolvedDate = businessDate != null ? businessDate : LocalDate.now(businessZone);
        OffsetDateTime beforeInstant = resolvedDate.plusDays(1).atStartOfDay(businessZone).toOffsetDateTime();

        Optional<CashOpeningReconciliationRepository.ClosedSessionSummary> previous =
                reconciliationRepository.findLatestClosedSession(register.id(), resolvedFund, beforeInstant);

        BigDecimal expected = previous.map(p -> money(p.actualClosingBalance())).orElse(money(BigDecimal.ZERO));
        CashReconciliationSettingsDto settings = reconciliationRepository.getSettings();

        CashOpeningReconciliationResponse latestRec = reconciliationRepository
                .findLatestForRegisterFundDate(register.id(), resolvedFund, resolvedDate)
                .map(CashOpeningReconciliationRepositoryImpl::toResponse)
                .orElse(null);

        return new OpeningReconciliationPreviewResponse(
                register.uuid(),
                register.name(),
                resolvedFund,
                resolvedDate,
                previous.isPresent(),
                previous.map(CashOpeningReconciliationRepository.ClosedSessionSummary::uuid).orElse(null),
                previous.map(CashOpeningReconciliationRepository.ClosedSessionSummary::closedAt).orElse(null),
                expected,
                expected,
                money(settings.openingVarianceTolerance()),
                Boolean.TRUE.equals(settings.requireApprovalAboveTolerance()),
                latestRec
        );
    }

    @Override
    @Transactional
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.OPEN")
    public ReconciledOpenSessionResponse openSessionWithReconciliation(UUID registerUuid, ReconciledOpenSessionRequest request) {
        CashRegister register = cashRegisterRepository.findRegisterByUuid(registerUuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cash register not found"));
        if (!register.active()) {
            throw new ClientValidationException("Cash register is inactive.");
        }
        FundType fundType = request.fundType() != null ? request.fundType() : FundType.PETTY_CASH;
        LocalDate businessDate = request.businessDate() != null ? request.businessDate() : LocalDate.now(businessZone);

        if (cashRegisterRepository.findOpenSessionForUpdate(registerUuid, fundType).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An open " + fundType.name() + " session already exists for this register.");
        }
        if (reconciliationRepository.findPendingForRegisterFundDate(register.id(), fundType, businessDate).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An opening variance approval is already pending for this register and fund.");
        }

        BigDecimal actualOpening = money(request.openingBalance());
        OffsetDateTime beforeInstant = businessDate.plusDays(1).atStartOfDay(businessZone).toOffsetDateTime();
        Optional<CashOpeningReconciliationRepository.ClosedSessionSummary> previous =
                reconciliationRepository.findLatestClosedSession(register.id(), fundType, beforeInstant);
        BigDecimal expectedOpening = previous.map(p -> money(p.actualClosingBalance())).orElse(money(BigDecimal.ZERO));
        BigDecimal difference = money(actualOpening.subtract(expectedOpening));

        int cmp = difference.compareTo(BigDecimal.ZERO);
        String varianceType = cmp == 0 ? "MATCHED" : (cmp < 0 ? "SHORTAGE" : "EXCESS");

        CashReconciliationSettingsDto settings = reconciliationRepository.getSettings();
        BigDecimal tolerance = money(settings.openingVarianceTolerance());
        boolean requireApproval = Boolean.TRUE.equals(settings.requireApprovalAboveTolerance());

        String reasonCode = null;
        String explanation = blankToNull(request.explanation());

        if (cmp != 0) {
            if (request.reasonCode() == null || request.reasonCode().isBlank()) {
                throw new ClientValidationException("A reason is mandatory when actual opening cash differs from expected opening cash.");
            }
            reasonCode = request.reasonCode().trim().toUpperCase();
            if (!VALID_REASONS.contains(reasonCode)) {
                throw new ClientValidationException("Invalid opening reconciliation reason code: " + reasonCode);
            }
            if (explanation == null || explanation.length() < 5) {
                throw new ClientValidationException("A meaningful explanation (at least 5 characters) is required for any opening cash variance.");
            }
            if ("OTHER".equals(reasonCode) && explanation.length() < 10) {
                throw new ClientValidationException("Detailed explanation (at least 10 characters) is required when reason is Other.");
            }
        }

        boolean exceedsTolerance = difference.abs().compareTo(tolerance) > 0;
        boolean needsApproval = cmp != 0 && requireApproval && exceedsTolerance && !canApproveVariance();

        Long userId = currentUserService.getCurrentUserId();
        String username = currentUsername();

        if (needsApproval) {
            CashOpeningReconciliationRepository.ReconciliationRow pending = reconciliationRepository.create(
                    register.id(),
                    fundType,
                    businessDate,
                    previous.map(CashOpeningReconciliationRepository.ClosedSessionSummary::id).orElse(null),
                    null,
                    expectedOpening,
                    actualOpening,
                    difference,
                    varianceType,
                    reasonCode,
                    explanation,
                    "PENDING_APPROVAL",
                    tolerance,
                    blankToNull(request.openingNotes()),
                    userId,
                    username,
                    request.linkedExpenseUuid(),
                    request.linkedMovementUuid()
            );
            auditReconciliation("CREATE", pending, "Opening cash variance submitted for manager approval");
            return new ReconciledOpenSessionResponse(
                    false,
                    true,
                    null,
                    CashOpeningReconciliationRepositoryImpl.toResponse(pending)
            );
        }

        CashRegisterSession session = cashRegisterRepository.openSession(
                UUID.randomUUID(),
                register.id(),
                userId,
                actualOpening,
                fundType
        );
        if (request.openingNotes() != null && !request.openingNotes().isBlank()) {
            cashRegisterRepository.updateSessionOpeningNotes(session.id(), request.openingNotes().trim());
        }

        String approvalStatus = cmp != 0 && requireApproval && exceedsTolerance ? "APPROVED" : "NOT_REQUIRED";
        CashOpeningReconciliationRepository.ReconciliationRow recRow = reconciliationRepository.create(
                register.id(),
                fundType,
                businessDate,
                previous.map(CashOpeningReconciliationRepository.ClosedSessionSummary::id).orElse(null),
                session.id(),
                expectedOpening,
                actualOpening,
                difference,
                varianceType,
                reasonCode,
                explanation,
                approvalStatus,
                tolerance,
                blankToNull(request.openingNotes()),
                userId,
                username,
                request.linkedExpenseUuid(),
                request.linkedMovementUuid()
        );
        if ("APPROVED".equals(approvalStatus)) {
            recRow = reconciliationRepository.markApproved(recRow.id(), session.id(), userId, username);
        }

        auditReconciliation("CREATE", recRow, "Cash session opened with opening reconciliation (" + varianceType + ")");

        CashSessionResponse sessionResp = new CashSessionResponse(
                session.uuid(),
                register.uuid(),
                register.name(),
                fundType,
                actualOpening,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                actualOpening,
                null,
                null,
                session.status(),
                session.openedAt(),
                null,
                username,
                null,
                blankToNull(request.openingNotes()),
                null
        );

        return new ReconciledOpenSessionResponse(
                true,
                false,
                sessionResp,
                CashOpeningReconciliationRepositoryImpl.toResponse(recRow)
        );
    }

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public PageResponse<CashOpeningReconciliationResponse> listReconciliations(String status, FundType fundType, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        String statusFilter = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        String fundFilter = fundType == null ? null : fundType.name();
        return reconciliationRepository.findPaged(statusFilter, fundFilter, safePage, safeSize);
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("CASH_REGISTER.APPROVE_VARIANCE")
    public CashOpeningReconciliationResponse approveReconciliation(UUID reconciliationUuid) {
        CashOpeningReconciliationRepository.ReconciliationRow row = reconciliationRepository.findByUuid(reconciliationUuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Opening reconciliation record not found."));
        if (!"PENDING_APPROVAL".equals(row.approvalStatus())) {
            throw new ClientValidationException("Only pending opening reconciliations can be approved.");
        }
        if (cashRegisterRepository.findOpenSessionForUpdate(row.registerUuid(), row.fundType()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An open " + row.fundType().name() + " session already exists for this register.");
        }

        CashRegisterSession session = cashRegisterRepository.openSession(
                UUID.randomUUID(),
                row.cashRegisterId(),
                row.submittedBy(),
                money(row.actualOpeningBalance()),
                row.fundType()
        );
        if (row.openingNotes() != null && !row.openingNotes().isBlank()) {
            cashRegisterRepository.updateSessionOpeningNotes(session.id(), row.openingNotes());
        }

        CashOpeningReconciliationRepository.ReconciliationRow updated = reconciliationRepository.markApproved(
                row.id(), session.id(), currentUserService.getCurrentUserId(), currentUsername()
        );
        auditReconciliation("APPROVE", updated, "Approved opening cash variance and opened session");
        return CashOpeningReconciliationRepositoryImpl.toResponse(updated);
    }

    @Override
    @Transactional
    @AdminOrManager
    @RequiresPermission("CASH_REGISTER.APPROVE_VARIANCE")
    public CashOpeningReconciliationResponse rejectReconciliation(UUID reconciliationUuid, RejectOpeningReconciliationRequest request) {
        CashOpeningReconciliationRepository.ReconciliationRow row = reconciliationRepository.findByUuid(reconciliationUuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Opening reconciliation record not found."));
        if (!"PENDING_APPROVAL".equals(row.approvalStatus())) {
            throw new ClientValidationException("Only pending opening reconciliations can be rejected.");
        }
        CashOpeningReconciliationRepository.ReconciliationRow updated = reconciliationRepository.markRejected(
                row.id(), currentUserService.getCurrentUserId(), currentUsername(), request.rejectionReason().trim()
        );
        auditReconciliation("UPDATE", updated, "Rejected opening cash variance: " + request.rejectionReason().trim());
        return CashOpeningReconciliationRepositoryImpl.toResponse(updated);
    }

    @Override
    @SalesAccess
    @RequiresPermission("CASH_REGISTER.VIEW")
    public CashReconciliationSettingsDto getSettings() {
        return reconciliationRepository.getSettings();
    }

    @Override
    @Transactional
    @AdminOnly
    @RequiresPermission("SETTINGS.CASH_RECONCILIATION.UPDATE")
    public CashReconciliationSettingsDto updateSettings(CashReconciliationSettingsDto request) {
        BigDecimal tolerance = money(request.openingVarianceTolerance());
        CashReconciliationSettingsDto updated = reconciliationRepository.updateSettings(
                tolerance, Boolean.TRUE.equals(request.requireApprovalAboveTolerance()), currentUsername()
        );
        auditLogService.log(
                "UPDATE",
                "CASH_RECONCILIATION_SETTINGS",
                "1",
                "Updated opening cash variance tolerance to " + tolerance,
                null,
                Map.of("openingVarianceTolerance", tolerance, "requireApprovalAboveTolerance", updated.requireApprovalAboveTolerance())
        );
        return updated;
    }

    private boolean canApproveVariance() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        return permissionService.hasPermission(auth, "CASH_REGISTER.APPROVE_VARIANCE");
    }

    private void auditReconciliation(String action, CashOpeningReconciliationRepository.ReconciliationRow row, String description) {
        Map<String, Object> data = new HashMap<>();
        data.put("reconciliationUuid", row.uuid().toString());
        data.put("registerName", row.registerName());
        data.put("fundType", row.fundType().name());
        data.put("businessDate", row.businessDate().toString());
        data.put("expectedOpeningBalance", row.expectedOpeningBalance());
        data.put("actualOpeningBalance", row.actualOpeningBalance());
        data.put("differenceAmount", row.differenceAmount());
        data.put("varianceType", row.varianceType());
        data.put("approvalStatus", row.approvalStatus());
        if (row.reasonCode() != null) data.put("reasonCode", row.reasonCode());
        if (row.explanation() != null) data.put("explanation", row.explanation());
        auditLogService.log(action, "CASH_OPENING_RECONCILIATION", row.uuid().toString(), description, null, data);
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : value.setScale(2, RoundingMode.HALF_UP);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "system" : auth.getName();
    }
}
