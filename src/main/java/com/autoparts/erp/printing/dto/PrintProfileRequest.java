package com.autoparts.erp.printing.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record PrintProfileRequest(
        @NotBlank(message = "Profile name is required.")
        @Size(max = 120, message = "Profile name cannot exceed 120 characters.")
        String profileName,

        @NotBlank(message = "Printer category is required.")
        String printerCategory,

        @NotBlank(message = "Paper size is required.")
        String paperSize,

        @NotNull(message = "Paper width is required.")
        @DecimalMin(value = "10.0", message = "Paper width must be at least 10 mm.")
        @DecimalMax(value = "1000.0", message = "Paper width cannot exceed 1000 mm.")
        BigDecimal paperWidth,

        @NotNull(message = "Paper height is required.")
        @DecimalMin(value = "10.0", message = "Paper height must be at least 10 mm.")
        @DecimalMax(value = "2000.0", message = "Paper height cannot exceed 2000 mm.")
        BigDecimal paperHeight,

        @NotBlank(message = "Orientation is required.")
        String orientation,

        @NotNull @DecimalMin("0.0") @DecimalMax("100.0") BigDecimal marginTop,
        @NotNull @DecimalMin("0.0") @DecimalMax("100.0") BigDecimal marginBottom,
        @NotNull @DecimalMin("0.0") @DecimalMax("100.0") BigDecimal marginLeft,
        @NotNull @DecimalMin("0.0") @DecimalMax("100.0") BigDecimal marginRight,

        @NotNull @Min(1) @Max(20) Integer copies,

        @NotNull @DecimalMin("0.25") @DecimalMax("2.00") BigDecimal scale,

        @NotBlank @Size(max = 32) String encoding,

        Boolean cutAfterPrint,
        Boolean drawerKick,
        @Size(max = 32) String barcodeFormat,
        @DecimalMin("5.0") @DecimalMax("500.0") BigDecimal labelWidth,
        @DecimalMin("5.0") @DecimalMax("500.0") BigDecimal labelHeight,
        @DecimalMin("0.0") @DecimalMax("50.0") BigDecimal labelGap,
        @Min(72) @Max(2400) Integer dpi,
        @Size(max = 500) String headerText,
        @Size(max = 500) String footerText,
        Boolean isSystemDefault
) {
}
