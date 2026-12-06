package com.autoparts.erp.printing;

import com.autoparts.erp.audit.service.AuditLogService;
import com.autoparts.erp.common.exception.ClientValidationException;
import com.autoparts.erp.printing.dto.DocumentPrintMappingDto;
import com.autoparts.erp.printing.dto.DocumentPrintMappingRequest;
import com.autoparts.erp.printing.dto.PrintJobCreateRequest;
import com.autoparts.erp.printing.dto.PrintJobDto;
import com.autoparts.erp.printing.dto.PrintProfileDto;
import com.autoparts.erp.printing.dto.PrintProfileRequest;
import com.autoparts.erp.printing.dto.PrinterDeviceDto;
import com.autoparts.erp.printing.dto.PrinterDeviceRequest;
import com.autoparts.erp.printing.repository.PrintingRepository;
import com.autoparts.erp.printing.serviceimpl.PrintingServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PrintingServiceImplTest {

    @Mock
    private PrintingRepository repository;

    @Mock
    private AuditLogService auditLogService;

    private PrintingServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PrintingServiceImpl(repository, auditLogService);
    }

    @Test
    void createPrinterClearsPreviousDefaultWhenSetAsDefault() {
        PrinterDeviceRequest request = new PrinterDeviceRequest(
                "Counter Thermal", "EPSON TM-T82", "THERMAL", "OS_INSTALLED",
                Map.of(), "ESC_POS", "ws-1", true, true, Instant.now()
        );
        PrinterDeviceDto saved = new PrinterDeviceDto(
                1L, UUID.randomUUID(), "Counter Thermal", "EPSON TM-T82", "THERMAL", "OS_INSTALLED",
                Map.of(), "ESC_POS", "ws-1", true, true, 0, Instant.now(), Instant.now(), Instant.now(), "admin", "admin"
        );
        when(repository.existsPrinterName("Counter Thermal", "ws-1", null)).thenReturn(false);
        when(repository.createPrinter(any(), any())).thenReturn(saved);

        PrinterDeviceDto result = service.createPrinter(request);

        assertEquals("Counter Thermal", result.printerName());
        verify(repository).clearDefaultPrinters("ws-1");
        verify(auditLogService).log(eq("CREATE"), eq("PRINTER_DEVICE"), eq("1"), any(), any(), any());
    }

    @Test
    void createPrinterRejectsIncompatibleProtocolForCategory() {
        PrinterDeviceRequest request = new PrinterDeviceRequest(
                "Office Laser", "HP LaserJet", "LASER", "OS_INSTALLED",
                Map.of(), "ESC_POS", "ws-1", false, true, null
        );
        assertThrows(ClientValidationException.class, () -> service.createPrinter(request));
    }

    @Test
    void createPrinterRejectsInvalidNetworkHost() {
        PrinterDeviceRequest request = new PrinterDeviceRequest(
                "Net Printer", "Zebra Net", "BARCODE_LABEL", "NETWORK",
                Map.of("host", "169.254.169.254", "port", 9100), "ZPL", "ws-1", false, true, null
        );
        assertThrows(ClientValidationException.class, () -> service.createPrinter(request));
    }

    @Test
    void deleteProfileRejectsWhenReferencedByMappings() {
        PrintProfileDto profile = new PrintProfileDto(
                2L, UUID.randomUUID(), "Custom A4", "LASER", "A4",
                new BigDecimal("210"), new BigDecimal("297"), "PORTRAIT",
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN,
                1, BigDecimal.ONE, "UTF-8", false, false, "CODE_128",
                null, null, null, 600, null, null, false, Instant.now(), Instant.now()
        );
        when(repository.findProfileById(2L)).thenReturn(Optional.of(profile));
        when(repository.isProfileReferencedByMappings(2L)).thenReturn(true);

        assertThrows(ClientValidationException.class, () -> service.deleteProfile(2L));
    }

    @Test
    void upsertMappingRejectsDisabledPrinter() {
        PrintProfileDto profile = new PrintProfileDto(
                1L, UUID.randomUUID(), "Thermal 80mm", "THERMAL", "RECEIPT_80MM",
                new BigDecimal("80"), new BigDecimal("297"), "PORTRAIT",
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                1, BigDecimal.ONE, "UTF-8", true, false, "CODE_128",
                null, null, null, 203, null, null, true, Instant.now(), Instant.now()
        );
        PrinterDeviceDto disabledPrinter = new PrinterDeviceDto(
                5L, UUID.randomUUID(), "Old POS", "POS-OLD", "THERMAL", "OS_INSTALLED",
                Map.of(), "OS_DRIVER", "ws-1", false, false, 0, null, Instant.now(), Instant.now(), "admin", "admin"
        );
        when(repository.findProfileById(1L)).thenReturn(Optional.of(profile));
        when(repository.findPrinterById(5L)).thenReturn(Optional.of(disabledPrinter));

        DocumentPrintMappingRequest req = new DocumentPrintMappingRequest(
                "SALES_INVOICE", 5L, 1L, 1, false, true, true, true
        );
        assertThrows(ClientValidationException.class, () -> service.upsertMapping(req));
    }

    @Test
    void createProfileRejectsDrawerKickForNonThermalCategory() {
        PrintProfileRequest req = new PrintProfileRequest(
                "Bad Laser Profile", "LASER", "A4",
                new BigDecimal("210"), new BigDecimal("297"), "PORTRAIT",
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN,
                1, BigDecimal.ONE, "UTF-8", false, true, null,
                null, null, null, 600, null, null, false
        );
        when(repository.existsProfileName("Bad Laser Profile", null)).thenReturn(false);

        assertThrows(ClientValidationException.class, () -> service.createProfile(req));
    }

    @Test
    void recordPrintJobPersistsValidJob() {
        PrintJobCreateRequest req = new PrintJobCreateRequest(
                "SALES_INVOICE", "sale-1", "INV-001", 1L, "Counter Thermal",
                1L, "Thermal 80mm", 1, "ELECTRON", "COMPLETED", null
        );
        PrintJobDto job = new PrintJobDto(
                10L, UUID.randomUUID(), "SALES_INVOICE", "sale-1", "INV-001",
                1L, "Counter Thermal", 1L, "Thermal 80mm", 1,
                "ELECTRON", "COMPLETED", null, "cashier", Instant.now(), Instant.now()
        );
        when(repository.createPrintJob(any(), any())).thenReturn(job);

        PrintJobDto saved = service.recordPrintJob(req);
        assertEquals("COMPLETED", saved.status());
        assertEquals("INV-001", saved.documentNumber());
    }
}
