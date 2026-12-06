package com.autoparts.erp.printing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;

public record PrinterDeviceRequest(
        @NotBlank(message = "Printer name is required.")
        @Size(max = 120, message = "Printer name cannot exceed 120 characters.")
        String printerName,

        @NotBlank(message = "System printer name is required.")
        @Size(max = 200, message = "System printer name cannot exceed 200 characters.")
        String systemPrinterName,

        @NotBlank(message = "Printer category is required.")
        String printerCategory,

        @NotBlank(message = "Connection type is required.")
        String connectionType,

        Map<String, Object> connectionConfig,

        @NotBlank(message = "Protocol is required.")
        String protocol,

        @Size(max = 120, message = "Workstation ID cannot exceed 120 characters.")
        String workstationId,

        Boolean isDefault,
        Boolean isEnabled,
        Instant lastDetectedAt
) {
}
