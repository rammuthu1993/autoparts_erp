package com.autoparts.erp.printing.service;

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

import java.util.List;

public interface PrintingService {

    List<PrinterDeviceDto> listPrinters(String workstationId);

    PrinterDeviceDto getPrinter(Long id);

    PrinterDeviceDto createPrinter(PrinterDeviceRequest request);

    PrinterDeviceDto updatePrinter(Long id, PrinterDeviceRequest request);

    void deletePrinter(Long id);

    PrinterDeviceDto setDefaultPrinter(Long id);

    PrinterDeviceDto updatePrinterStatus(Long id, boolean enabled);

    List<PrintProfileDto> listProfiles();

    PrintProfileDto createProfile(PrintProfileRequest request);

    PrintProfileDto updateProfile(Long id, PrintProfileRequest request);

    void deleteProfile(Long id);

    List<DocumentPrintMappingDto> listMappings();

    DocumentPrintMappingDto getMappingByDocumentType(String documentType);

    DocumentPrintMappingDto upsertMapping(DocumentPrintMappingRequest request);

    List<PrintTemplateDto> listTemplates();

    PrintTemplateDto createTemplate(PrintTemplateRequest request);

    PrintTemplateDto updateTemplate(Long id, PrintTemplateRequest request);

    PrintTemplateDto setDefaultTemplate(Long id);

    PageResponse<PrintJobDto> listPrintJobs(int page, int size, String documentType, String status);

    PrintJobDto getPrintJob(Long id);

    PrintJobDto recordPrintJob(PrintJobCreateRequest request);

    PrintJobDto updatePrintJobStatus(Long id, PrintJobStatusUpdateRequest request);
}
