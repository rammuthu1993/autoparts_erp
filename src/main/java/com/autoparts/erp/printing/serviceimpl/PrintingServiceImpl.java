package com.autoparts.erp.printing.serviceimpl;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.common.exception.ClientValidationException;
import com.autoparts.erp.printing.dto.DocumentPrintMappingDto;
import com.autoparts.erp.printing.dto.DocumentPrintMappingRequest;
import com.autoparts.erp.printing.dto.PrintJobCreateRequest;
import com.autoparts.erp.printing.dto.PrintJobDto;
import com.autoparts.erp.printing.dto.PrintJobStatusUpdateRequest;
import com.autoparts.erp.printing.dto.PrintProfileDto;
import com.autoparts.erp.printing.dto.PrintProfileRequest;
import com.autoparts.erp.printing.dto.PrintTemplateDto;
import com.autoparts.erp.printing.dto.PrintTemplateRequest;
import com.autoparts.erp.printing.dto.PrinterDeviceDto;
import com.autoparts.erp.printing.dto.PrinterDeviceRequest;
import com.autoparts.erp.printing.repository.PrintingRepository;
import com.autoparts.erp.printing.service.PrintingService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class PrintingServiceImpl implements PrintingService {

    private static final Set<String> PRINTER_CATEGORIES = Set.of(
            "THERMAL", "LASER", "INKJET", "BARCODE_LABEL", "DOT_MATRIX"
    );
    private static final Set<String> CONNECTION_TYPES = Set.of(
            "OS_INSTALLED", "USB_DRIVER", "NETWORK", "BROWSER_DIALOG"
    );
    private static final Set<String> PROTOCOLS = Set.of(
            "OS_DRIVER", "ESC_POS", "ZPL", "TSPL"
    );
    private static final Set<String> PAPER_SIZES = Set.of(
            "A4", "A5", "LETTER", "LEGAL",
            "RECEIPT_58MM", "RECEIPT_80MM",
            "LABEL_50X25MM", "LABEL_40X30MM", "LABEL_100X50MM",
            "CONTINUOUS_80COL", "CUSTOM"
    );
    private static final Set<String> ORIENTATIONS = Set.of("PORTRAIT", "LANDSCAPE");
    private static final Set<String> LAYOUT_TYPES = Set.of(
            "THERMAL_RECEIPT", "A4_DOCUMENT", "A5_DOCUMENT", "BARCODE_LABEL", "DOT_MATRIX"
    );
    private static final Set<String> ENVIRONMENTS = Set.of("BROWSER", "ELECTRON");
    private static final Set<String> JOB_STATUSES = Set.of(
            "QUEUED", "PROCESSING", "SUBMITTED_TO_OS", "DIALOG_OPENED", "COMPLETED", "FAILED", "CANCELLED"
    );
    private static final Pattern SAFE_HOST_PATTERN = Pattern.compile("^[a-zA-Z0-9.-]{1,253}$");

    private final PrintingRepository repository;
    private final AuditLogService auditLogService;

    public PrintingServiceImpl(PrintingRepository repository, AuditLogService auditLogService) {
        this.repository = repository;
        this.auditLogService = auditLogService;
    }

    @Override
    public List<PrinterDeviceDto> listPrinters(String workstationId) {
        String normalized = workstationId == null || workstationId.isBlank() ? null : workstationId.trim();
        return repository.findAllPrinters(normalized);
    }

    @Override
    public PrinterDeviceDto getPrinter(Long id) {
        return repository.findPrinterById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Printer device not found."));
    }

    @Override
    @Transactional
    public PrinterDeviceDto createPrinter(PrinterDeviceRequest request) {
        PrinterDeviceRequest sanitized = validateAndSanitizePrinter(request, null);
        String username = currentUsername();
        if (Boolean.TRUE.equals(sanitized.isDefault())) {
            repository.clearDefaultPrinters(sanitized.workstationId());
        }
        PrinterDeviceDto created = repository.createPrinter(sanitized, username);
        auditLogService.log(
                "CREATE", "PRINTER_DEVICE", String.valueOf(created.id()),
                "Registered printer device " + created.printerName(),
                null, Map.of("printerName", created.printerName(), "category", created.printerCategory(), "protocol", created.protocol())
        );
        return created;
    }

    @Override
    @Transactional
    public PrinterDeviceDto updatePrinter(Long id, PrinterDeviceRequest request) {
        PrinterDeviceDto existing = getPrinter(id);
        PrinterDeviceRequest sanitized = validateAndSanitizePrinter(request, id);
        String username = currentUsername();
        if (Boolean.TRUE.equals(sanitized.isDefault())) {
            repository.clearDefaultPrinters(sanitized.workstationId());
        }
        PrinterDeviceDto updated = repository.updatePrinter(id, sanitized, username);
        auditLogService.log(
                "UPDATE", "PRINTER_DEVICE", String.valueOf(id),
                "Updated printer device " + updated.printerName(),
                Map.of("printerName", existing.printerName(), "category", existing.printerCategory()),
                Map.of("printerName", updated.printerName(), "category", updated.printerCategory())
        );
        return updated;
    }

    @Override
    @Transactional
    public void deletePrinter(Long id) {
        PrinterDeviceDto existing = getPrinter(id);
        repository.clearPrinterFromMappings(id);
        repository.deletePrinter(id);
        auditLogService.log(
                "DELETE", "PRINTER_DEVICE", String.valueOf(id),
                "Removed printer device " + existing.printerName(),
                Map.of("printerName", existing.printerName()), null
        );
    }

    @Override
    @Transactional
    public PrinterDeviceDto setDefaultPrinter(Long id) {
        PrinterDeviceDto existing = getPrinter(id);
        if (!existing.isEnabled()) {
            throw new ClientValidationException("Disabled printer cannot be set as the default printer.");
        }
        repository.clearDefaultPrinters(existing.workstationId());
        PrinterDeviceDto updated = repository.setDefaultPrinter(id, currentUsername());
        auditLogService.log(
                "UPDATE", "PRINTER_DEVICE", String.valueOf(id),
                "Set default printer to " + updated.printerName(),
                Map.of("isDefault", existing.isDefault()), Map.of("isDefault", true)
        );
        return updated;
    }

    @Override
    @Transactional
    public PrinterDeviceDto updatePrinterStatus(Long id, boolean enabled) {
        PrinterDeviceDto existing = getPrinter(id);
        if (!enabled && existing.isDefault()) {
            throw new ClientValidationException("Cannot disable the default printer. Set another printer as default first.");
        }
        PrinterDeviceDto updated = repository.updatePrinterStatus(id, enabled, currentUsername());
        auditLogService.log(
                "UPDATE", "PRINTER_DEVICE", String.valueOf(id),
                (enabled ? "Enabled" : "Disabled") + " printer device " + updated.printerName(),
                Map.of("isEnabled", existing.isEnabled()), Map.of("isEnabled", enabled)
        );
        return updated;
    }

    @Override
    public List<PrintProfileDto> listProfiles() {
        return repository.findAllProfiles();
    }

    @Override
    @Transactional
    public PrintProfileDto createProfile(PrintProfileRequest request) {
        validateProfile(request, null);
        PrintProfileDto created = repository.createProfile(request);
        auditLogService.log(
                "CREATE", "PRINT_PROFILE", String.valueOf(created.id()),
                "Created print profile " + created.profileName(),
                null, Map.of("profileName", created.profileName(), "paperSize", created.paperSize())
        );
        return created;
    }

    @Override
    @Transactional
    public PrintProfileDto updateProfile(Long id, PrintProfileRequest request) {
        PrintProfileDto existing = repository.findProfileById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Print profile not found."));
        validateProfile(request, id);
        PrintProfileDto updated = repository.updateProfile(id, request);
        auditLogService.log(
                "UPDATE", "PRINT_PROFILE", String.valueOf(id),
                "Updated print profile " + updated.profileName(),
                Map.of("profileName", existing.profileName(), "paperSize", existing.paperSize()),
                Map.of("profileName", updated.profileName(), "paperSize", updated.paperSize())
        );
        return updated;
    }

    @Override
    @Transactional
    public void deleteProfile(Long id) {
        PrintProfileDto existing = repository.findProfileById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Print profile not found."));
        if (existing.isSystemDefault()) {
            throw new ClientValidationException("System default print profiles cannot be deleted.");
        }
        if (repository.isProfileReferencedByMappings(id)) {
            throw new ClientValidationException("Cannot delete print profile while it is assigned to a document mapping.");
        }
        repository.deleteProfile(id);
        auditLogService.log(
                "DELETE", "PRINT_PROFILE", String.valueOf(id),
                "Deleted print profile " + existing.profileName(),
                Map.of("profileName", existing.profileName()), null
        );
    }

    @Override
    public List<DocumentPrintMappingDto> listMappings() {
        return repository.findAllMappings();
    }

    @Override
    public DocumentPrintMappingDto getMappingByDocumentType(String documentType) {
        String normalized = normalizeUpper(documentType, "Document type");
        return repository.findMappingByDocumentType(normalized)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document print mapping not found for " + normalized));
    }

    @Override
    @Transactional
    public DocumentPrintMappingDto upsertMapping(DocumentPrintMappingRequest request) {
        repository.findProfileById(request.printProfileId())
                .orElseThrow(() -> new ClientValidationException("Selected print profile does not exist."));
        if (request.printerDeviceId() != null) {
            PrinterDeviceDto printer = repository.findPrinterById(request.printerDeviceId())
                    .orElseThrow(() -> new ClientValidationException("Selected printer device does not exist."));
            if (!printer.isEnabled()) {
                throw new ClientValidationException("Cannot map a document type to a disabled printer device.");
            }
        }
        DocumentPrintMappingDto saved = repository.upsertMapping(request);
        auditLogService.log(
                "UPDATE", "DOCUMENT_PRINT_MAPPING", saved.documentType(),
                "Updated print mapping for " + saved.documentType(),
                null, Map.of("documentType", saved.documentType(), "profileId", saved.printProfileId())
        );
        return saved;
    }

    @Override
    public List<PrintTemplateDto> listTemplates() {
        return repository.findAllTemplates();
    }

    @Override
    @Transactional
    public PrintTemplateDto createTemplate(PrintTemplateRequest request) {
        validateTemplate(request, null);
        String docType = normalizeUpper(request.documentType(), "Document type");
        if (Boolean.TRUE.equals(request.isDefault())) {
            repository.clearDefaultTemplatesForDocumentType(docType);
        }
        PrintTemplateDto created = repository.createTemplate(request);
        auditLogService.log(
                "CREATE", "PRINT_TEMPLATE", String.valueOf(created.id()),
                "Created print template " + created.templateName(),
                null, Map.of("templateName", created.templateName(), "documentType", created.documentType())
        );
        return created;
    }

    @Override
    @Transactional
    public PrintTemplateDto updateTemplate(Long id, PrintTemplateRequest request) {
        repository.findTemplateById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Print template not found."));
        validateTemplate(request, id);
        String docType = normalizeUpper(request.documentType(), "Document type");
        if (Boolean.TRUE.equals(request.isDefault())) {
            repository.clearDefaultTemplatesForDocumentType(docType);
        }
        PrintTemplateDto updated = repository.updateTemplate(id, request);
        auditLogService.log(
                "UPDATE", "PRINT_TEMPLATE", String.valueOf(id),
                "Updated print template " + updated.templateName(),
                null, Map.of("templateName", updated.templateName(), "documentType", updated.documentType())
        );
        return updated;
    }

    @Override
    @Transactional
    public PrintTemplateDto setDefaultTemplate(Long id) {
        PrintTemplateDto existing = repository.findTemplateById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Print template not found."));
        repository.clearDefaultTemplatesForDocumentType(existing.documentType());
        return repository.setDefaultTemplate(id);
    }

    @Override
    public PageResponse<PrintJobDto> listPrintJobs(int page, int size, String documentType, String status) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        String docFilter = documentType == null || documentType.isBlank() ? null : documentType.trim().toUpperCase();
        String statusFilter = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        if (statusFilter != null && !JOB_STATUSES.contains(statusFilter)) {
            throw new ClientValidationException("Invalid print job status filter.");
        }
        return repository.findPrintJobs(safePage, safeSize, docFilter, statusFilter);
    }

    @Override
    public PrintJobDto getPrintJob(Long id) {
        return repository.findPrintJobById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Print job not found."));
    }

    @Override
    @Transactional
    public PrintJobDto recordPrintJob(PrintJobCreateRequest request) {
        String env = normalizeUpper(request.executionEnvironment(), "Execution environment");
        if (!ENVIRONMENTS.contains(env)) {
            throw new ClientValidationException("Unsupported execution environment: " + env);
        }
        String status = normalizeUpper(request.status(), "Status");
        if (!JOB_STATUSES.contains(status)) {
            throw new ClientValidationException("Unsupported print job status: " + status);
        }
        return repository.createPrintJob(request, currentUsername());
    }

    @Override
    @Transactional
    public PrintJobDto updatePrintJobStatus(Long id, PrintJobStatusUpdateRequest request) {
        getPrintJob(id);
        String status = normalizeUpper(request.status(), "Status");
        if (!JOB_STATUSES.contains(status)) {
            throw new ClientValidationException("Unsupported print job status: " + status);
        }
        return repository.updatePrintJobStatus(id, status, request.errorMessage());
    }

    private PrinterDeviceRequest validateAndSanitizePrinter(PrinterDeviceRequest request, Long excludeId) {
        String category = normalizeUpper(request.printerCategory(), "Printer category");
        if (!PRINTER_CATEGORIES.contains(category)) {
            throw new ClientValidationException("Invalid printer category: " + category);
        }
        String connectionType = normalizeUpper(request.connectionType(), "Connection type");
        if (!CONNECTION_TYPES.contains(connectionType)) {
            throw new ClientValidationException("Invalid connection type: " + connectionType);
        }
        String protocol = normalizeUpper(request.protocol(), "Protocol");
        if (!PROTOCOLS.contains(protocol)) {
            throw new ClientValidationException("Invalid printer protocol: " + protocol);
        }
        if ("ESC_POS".equals(protocol) && !"THERMAL".equals(category)) {
            throw new ClientValidationException("ESC/POS protocol is only valid for THERMAL printers.");
        }
        if (("ZPL".equals(protocol) || "TSPL".equals(protocol)) && !"BARCODE_LABEL".equals(category)) {
            throw new ClientValidationException(protocol + " protocol is only valid for BARCODE_LABEL printers.");
        }

        String workstationId = request.workstationId() == null || request.workstationId().isBlank()
                ? null : request.workstationId().trim();
        if (repository.existsPrinterName(request.printerName().trim(), workstationId, excludeId)) {
            throw new ClientValidationException("A printer named '" + request.printerName().trim() + "' already exists for this workstation.");
        }

        Map<String, Object> safeConfig = sanitizeConnectionConfig(connectionType, request.connectionConfig());
        return new PrinterDeviceRequest(
                request.printerName().trim(),
                request.systemPrinterName().trim(),
                category,
                connectionType,
                safeConfig,
                protocol,
                workstationId,
                request.isDefault(),
                request.isEnabled(),
                request.lastDetectedAt()
        );
    }

    private Map<String, Object> sanitizeConnectionConfig(String connectionType, Map<String, Object> raw) {
        Map<String, Object> safe = new HashMap<>();
        if (raw != null) {
            for (Map.Entry<String, Object> entry : raw.entrySet()) {
                String key = entry.getKey() == null ? "" : entry.getKey().toLowerCase();
                if (key.contains("password") || key.contains("secret") || key.contains("token") || key.contains("credential")) {
                    continue;
                }
                safe.put(entry.getKey(), entry.getValue());
            }
        }
        if ("NETWORK".equals(connectionType)) {
            Object hostObj = safe.get("host");
            String host = hostObj == null ? "" : String.valueOf(hostObj).trim();
            if (host.isEmpty() || !SAFE_HOST_PATTERN.matcher(host).matches() || "169.254.169.254".equals(host)) {
                throw new ClientValidationException("Network printer requires a valid hostname or IPv4 address.");
            }
            Object portObj = safe.getOrDefault("port", 9100);
            int port;
            try {
                port = Integer.parseInt(String.valueOf(portObj));
            } catch (NumberFormatException ex) {
                throw new ClientValidationException("Network printer port must be a valid integer between 1 and 65535.");
            }
            if (port < 1 || port > 65535) {
                throw new ClientValidationException("Network printer port must be between 1 and 65535.");
            }
            safe.put("host", host);
            safe.put("port", port);
        }
        return safe;
    }

    private void validateProfile(PrintProfileRequest request, Long excludeId) {
        String category = normalizeUpper(request.printerCategory(), "Printer category");
        if (!PRINTER_CATEGORIES.contains(category)) {
            throw new ClientValidationException("Invalid printer category: " + category);
        }
        String paperSize = normalizeUpper(request.paperSize(), "Paper size");
        if (!PAPER_SIZES.contains(paperSize)) {
            throw new ClientValidationException("Invalid paper size: " + paperSize);
        }
        String orientation = normalizeUpper(request.orientation(), "Orientation");
        if (!ORIENTATIONS.contains(orientation)) {
            throw new ClientValidationException("Invalid orientation: " + orientation);
        }
        if (repository.existsProfileName(request.profileName().trim(), excludeId)) {
            throw new ClientValidationException("Print profile '" + request.profileName().trim() + "' already exists.");
        }
        if (Boolean.TRUE.equals(request.cutAfterPrint()) && !"THERMAL".equals(category)) {
            throw new ClientValidationException("Cut-paper option is only supported for THERMAL printer profiles.");
        }
        if (Boolean.TRUE.equals(request.drawerKick()) && !"THERMAL".equals(category)) {
            throw new ClientValidationException("Cash drawer kick is only supported for THERMAL printer profiles.");
        }
    }

    private void validateTemplate(PrintTemplateRequest request, Long excludeId) {
        String docType = normalizeUpper(request.documentType(), "Document type");
        String layoutType = normalizeUpper(request.layoutType(), "Layout type");
        if (!LAYOUT_TYPES.contains(layoutType)) {
            throw new ClientValidationException("Invalid layout type: " + layoutType);
        }
        if (repository.existsTemplateName(docType, request.templateName().trim(), excludeId)) {
            throw new ClientValidationException("Template '" + request.templateName().trim() + "' already exists for " + docType + ".");
        }
    }

    private static String normalizeUpper(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new ClientValidationException(fieldName + " is required.");
        }
        return value.trim().toUpperCase();
    }

    private static String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "system" : auth.getName();
    }
}
