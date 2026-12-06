package com.autoparts.erp.printing.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record PrinterDeviceDto(
        Long id,
        UUID uuid,
        String printerName,
        String systemPrinterName,
        String printerCategory,
        String connectionType,
        Map<String, Object> connectionConfig,
        String protocol,
        String workstationId,
        boolean isDefault,
        boolean isEnabled,
        int assignedDocumentCount,
        Instant lastDetectedAt,
        Instant createdAt,
        Instant updatedAt,
        String createdBy,
        String updatedBy
) {
}
