package com.autoparts.erp.printing.controller;

import com.autoparts.erp.auth.security.annotation.AuthenticatedUser;
import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.common.dto.PageResponse;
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
import com.autoparts.erp.printing.dto.PrinterStatusPatchRequest;
import com.autoparts.erp.printing.service.PrintingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/settings/printing")
@AuthenticatedUser
public class PrintingController {

    private final PrintingService service;

    public PrintingController(PrintingService service) {
        this.service = service;
    }

    // --- Printer Devices ---

    @GetMapping("/printers")
    @RequiresPermission("PRINTING.EXECUTE")
    public ResponseEntity<List<PrinterDeviceDto>> listPrinters(
            @RequestParam(required = false) String workstationId
    ) {
        return ResponseEntity.ok(service.listPrinters(workstationId));
    }

    @GetMapping("/printers/{id}")
    @RequiresPermission("SETTINGS.PRINTING.VIEW")
    public ResponseEntity<PrinterDeviceDto> getPrinter(@PathVariable Long id) {
        return ResponseEntity.ok(service.getPrinter(id));
    }

    @PostMapping("/printers")
    @RequiresPermission("SETTINGS.PRINTING.CREATE")
    public ResponseEntity<PrinterDeviceDto> createPrinter(@Valid @RequestBody PrinterDeviceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createPrinter(request));
    }

    @PutMapping("/printers/{id}")
    @RequiresPermission("SETTINGS.PRINTING.UPDATE")
    public ResponseEntity<PrinterDeviceDto> updatePrinter(
            @PathVariable Long id,
            @Valid @RequestBody PrinterDeviceRequest request
    ) {
        return ResponseEntity.ok(service.updatePrinter(id, request));
    }

    @DeleteMapping("/printers/{id}")
    @RequiresPermission("SETTINGS.PRINTING.DELETE")
    public ResponseEntity<Void> deletePrinter(@PathVariable Long id) {
        service.deletePrinter(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/printers/{id}/default")
    @RequiresPermission("SETTINGS.PRINTING.UPDATE")
    public ResponseEntity<PrinterDeviceDto> setDefaultPrinter(@PathVariable Long id) {
        return ResponseEntity.ok(service.setDefaultPrinter(id));
    }

    @PatchMapping("/printers/{id}/status")
    @RequiresPermission("SETTINGS.PRINTING.UPDATE")
    public ResponseEntity<PrinterDeviceDto> updatePrinterStatus(
            @PathVariable Long id,
            @Valid @RequestBody PrinterStatusPatchRequest request
    ) {
        return ResponseEntity.ok(service.updatePrinterStatus(id, Boolean.TRUE.equals(request.isEnabled())));
    }

    // --- Print Profiles ---

    @GetMapping("/profiles")
    @RequiresPermission("PRINTING.EXECUTE")
    public ResponseEntity<List<PrintProfileDto>> listProfiles() {
        return ResponseEntity.ok(service.listProfiles());
    }

    @PostMapping("/profiles")
    @RequiresPermission("SETTINGS.PRINTING.CREATE")
    public ResponseEntity<PrintProfileDto> createProfile(@Valid @RequestBody PrintProfileRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createProfile(request));
    }

    @PutMapping("/profiles/{id}")
    @RequiresPermission("SETTINGS.PRINTING.UPDATE")
    public ResponseEntity<PrintProfileDto> updateProfile(
            @PathVariable Long id,
            @Valid @RequestBody PrintProfileRequest request
    ) {
        return ResponseEntity.ok(service.updateProfile(id, request));
    }

    @DeleteMapping("/profiles/{id}")
    @RequiresPermission("SETTINGS.PRINTING.DELETE")
    public ResponseEntity<Void> deleteProfile(@PathVariable Long id) {
        service.deleteProfile(id);
        return ResponseEntity.noContent().build();
    }

    // --- Document Mappings ---

    @GetMapping("/mappings")
    @RequiresPermission("PRINTING.EXECUTE")
    public ResponseEntity<List<DocumentPrintMappingDto>> listMappings() {
        return ResponseEntity.ok(service.listMappings());
    }

    @GetMapping("/mappings/{documentType}")
    @RequiresPermission("PRINTING.EXECUTE")
    public ResponseEntity<DocumentPrintMappingDto> getMappingByDocumentType(@PathVariable String documentType) {
        return ResponseEntity.ok(service.getMappingByDocumentType(documentType));
    }

    @PutMapping("/mappings")
    @RequiresPermission("SETTINGS.PRINTING.UPDATE")
    public ResponseEntity<DocumentPrintMappingDto> upsertMapping(@Valid @RequestBody DocumentPrintMappingRequest request) {
        return ResponseEntity.ok(service.upsertMapping(request));
    }

    // --- Print Templates ---

    @GetMapping("/templates")
    @RequiresPermission("PRINTING.EXECUTE")
    public ResponseEntity<List<PrintTemplateDto>> listTemplates() {
        return ResponseEntity.ok(service.listTemplates());
    }

    @PostMapping("/templates")
    @RequiresPermission("SETTINGS.PRINTING.CREATE")
    public ResponseEntity<PrintTemplateDto> createTemplate(@Valid @RequestBody PrintTemplateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createTemplate(request));
    }

    @PutMapping("/templates/{id}")
    @RequiresPermission("SETTINGS.PRINTING.UPDATE")
    public ResponseEntity<PrintTemplateDto> updateTemplate(
            @PathVariable Long id,
            @Valid @RequestBody PrintTemplateRequest request
    ) {
        return ResponseEntity.ok(service.updateTemplate(id, request));
    }

    @PatchMapping("/templates/{id}/default")
    @RequiresPermission("SETTINGS.PRINTING.UPDATE")
    public ResponseEntity<PrintTemplateDto> setDefaultTemplate(@PathVariable Long id) {
        return ResponseEntity.ok(service.setDefaultTemplate(id));
    }

    // --- Print History / Jobs ---

    @GetMapping("/jobs")
    @RequiresPermission("SETTINGS.PRINTING.VIEW")
    public ResponseEntity<PageResponse<PrintJobDto>> listPrintJobs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String documentType,
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(service.listPrintJobs(page, size, documentType, status));
    }

    @GetMapping("/jobs/{id}")
    @RequiresPermission("SETTINGS.PRINTING.VIEW")
    public ResponseEntity<PrintJobDto> getPrintJob(@PathVariable Long id) {
        return ResponseEntity.ok(service.getPrintJob(id));
    }

    @PostMapping("/jobs")
    @RequiresPermission("PRINTING.EXECUTE")
    public ResponseEntity<PrintJobDto> recordPrintJob(@Valid @RequestBody PrintJobCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.recordPrintJob(request));
    }

    @PatchMapping("/jobs/{id}/status")
    @RequiresPermission("PRINTING.EXECUTE")
    public ResponseEntity<PrintJobDto> updatePrintJobStatus(
            @PathVariable Long id,
            @Valid @RequestBody PrintJobStatusUpdateRequest request
    ) {
        return ResponseEntity.ok(service.updatePrintJobStatus(id, request));
    }
}
