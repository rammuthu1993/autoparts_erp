package com.autoparts.erp.printing.dto;

import java.time.Instant;
import java.util.UUID;

public record DocumentPrintMappingDto(
        Long id,
        UUID uuid,
        String documentType,
        Long printerDeviceId,
        String printerName,
        String systemPrinterName,
        boolean printerEnabled,
        Long printProfileId,
        String profileName,
        int defaultCopies,
        boolean autoPrint,
        boolean requirePreview,
        boolean allowManualOverride,
        boolean isEnabled,
        Instant createdAt,
        Instant updatedAt
) {
}
