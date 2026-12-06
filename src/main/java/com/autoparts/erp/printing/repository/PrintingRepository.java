package com.autoparts.erp.printing.repository;

import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.printing.dto.DocumentPrintMappingDto;
import com.autoparts.erp.printing.dto.DocumentPrintMappingRequest;
import com.autoparts.erp.printing.dto.PrintJobCreateRequest;
import com.autoparts.erp.printing.dto.PrintJobDto;
import com.autoparts.erp.printing.dto.PrintProfileDto;
import com.autoparts.erp.printing.dto.PrintProfileRequest;
import com.autoparts.erp.printing.dto.PrintTemplateDto;
import com.autoparts.erp.printing.dto.PrintTemplateRequest;
import com.autoparts.erp.printing.dto.PrinterDeviceDto;
import com.autoparts.erp.printing.dto.PrinterDeviceRequest;

import java.util.List;
import java.util.Optional;

public interface PrintingRepository {

    List<PrinterDeviceDto> findAllPrinters(String workstationId);

    Optional<PrinterDeviceDto> findPrinterById(Long id);

    boolean existsPrinterName(String printerName, String workstationId, Long excludeId);

    PrinterDeviceDto createPrinter(PrinterDeviceRequest request, String username);

    PrinterDeviceDto updatePrinter(Long id, PrinterDeviceRequest request, String username);

    void clearDefaultPrinters(String workstationId);

    PrinterDeviceDto setDefaultPrinter(Long id, String username);

    PrinterDeviceDto updatePrinterStatus(Long id, boolean enabled, String username);

    void clearPrinterFromMappings(Long printerId);

    void deletePrinter(Long id);

    List<PrintProfileDto> findAllProfiles();

    Optional<PrintProfileDto> findProfileById(Long id);

    boolean existsProfileName(String profileName, Long excludeId);

    boolean isProfileReferencedByMappings(Long profileId);

    PrintProfileDto createProfile(PrintProfileRequest request);

    PrintProfileDto updateProfile(Long id, PrintProfileRequest request);

    void deleteProfile(Long id);

    List<DocumentPrintMappingDto> findAllMappings();

    Optional<DocumentPrintMappingDto> findMappingByDocumentType(String documentType);

    DocumentPrintMappingDto upsertMapping(DocumentPrintMappingRequest request);

    List<PrintTemplateDto> findAllTemplates();

    Optional<PrintTemplateDto> findTemplateById(Long id);

    boolean existsTemplateName(String documentType, String templateName, Long excludeId);

    PrintTemplateDto createTemplate(PrintTemplateRequest request);

    PrintTemplateDto updateTemplate(Long id, PrintTemplateRequest request);

    void clearDefaultTemplatesForDocumentType(String documentType);

    PrintTemplateDto setDefaultTemplate(Long id);

    PageResponse<PrintJobDto> findPrintJobs(int page, int size, String documentType, String status);

    Optional<PrintJobDto> findPrintJobById(Long id);

    PrintJobDto createPrintJob(PrintJobCreateRequest request, String requestedBy);

    PrintJobDto updatePrintJobStatus(Long id, String status, String errorMessage);
}
