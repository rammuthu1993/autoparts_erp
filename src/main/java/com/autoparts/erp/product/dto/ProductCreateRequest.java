package com.autoparts.erp.product.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public record ProductCreateRequest(
        @NotBlank(message = "Product code is required")
        @Size(max = 50, message = "Product code cannot exceed 50 characters")
        @Pattern(
                regexp = "^[A-Za-z0-9][A-Za-z0-9_-]*$",
                message = "Product code can contain only letters, numbers, hyphens, and underscores"
        )
        String productCode,

        @NotBlank
        @Size(max = 100)
        String partNo,

        @NotBlank
        @Size(max = 200)
        @Pattern(
                regexp = "^[a-zA-Z0-9 .,_\\*#@&()/\\-]+$",
                message = "Product name can contain only letters, numbers, spaces, and these special characters: . , _ * # @ & ( ) / -"
        )
        String name,

        @Size(max = 1000)
        String description,

        @NotNull
        @Positive
        Long categoryId,

        @NotNull
        @Positive
        Long brandId,

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        BigDecimal purchasePrice,

        @NotNull
        @DecimalMin("0.00")
        @Digits(integer = 10, fraction = 2)
        BigDecimal sellingPrice,

        @DecimalMin("0.000")
        @Digits(integer = 9, fraction = 3)
        BigDecimal qty,

        @NotNull
        @DecimalMin("0.000")
        @Digits(integer = 9, fraction = 3)
        BigDecimal minimumStock,

        @NotBlank
        @Size(max = 20)
        String unit,

        UUID taxRateUuid,

        @Size(max = 20)
        @Pattern(regexp = "^[0-9A-Za-z]*$", message = "Invalid HSN code")
        String hsnCode,

        @DecimalMin("0.00")
        @DecimalMax("100.00")
        @Digits(integer = 3, fraction = 2)
        BigDecimal purchasePercentage,

        @DecimalMin("0.00")
        @DecimalMax("100.00")
        @Digits(integer = 3, fraction = 2)
        BigDecimal salesPercentage
) {}
