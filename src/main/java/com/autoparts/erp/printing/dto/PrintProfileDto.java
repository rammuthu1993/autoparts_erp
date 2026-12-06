package com.autoparts.erp.printing.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PrintProfileDto(
        Long id,
        UUID uuid,
        String profileName,
        String printerCategory,
        String paperSize,
        BigDecimal paperWidth,
        BigDecimal paperHeight,
        String orientation,
        BigDecimal marginTop,
        BigDecimal marginBottom,
        BigDecimal marginLeft,
        BigDecimal marginRight,
        int copies,
        BigDecimal scale,
        String encoding,
        boolean cutAfterPrint,
        boolean drawerKick,
        String barcodeFormat,
        BigDecimal labelWidth,
        BigDecimal labelHeight,
        BigDecimal labelGap,
        Integer dpi,
        String headerText,
        String footerText,
        boolean isSystemDefault,
        Instant createdAt,
        Instant updatedAt
) {
}
