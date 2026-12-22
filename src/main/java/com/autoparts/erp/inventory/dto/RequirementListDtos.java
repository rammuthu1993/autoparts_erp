package com.autoparts.erp.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class RequirementListDtos {
    private RequirementListDtos() {}

    public record ItemRequest(
            UUID productUuid,
            @NotBlank @Size(max = 200) String displayName,
            @Size(max = 120) String brandName,
            @Size(max = 100) String partNo,
            @Size(max = 500) String description,
            @NotNull @DecimalMin("0.001") BigDecimal requiredQty,
            @Size(max = 500) String remarks
    ) {}

    public record SaveListRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 30) String status,
            @Size(max = 1000) String notes,
            @NotEmpty List<@Valid ItemRequest> items
    ) {}

    public record UpdateStatusRequest(
            @NotBlank @Size(max = 30) String status
    ) {}

    public record ItemResponse(
            UUID uuid,
            UUID productUuid,
            String displayName,
            String originalProductName,
            String productCode,
            String partNo,
            String brandName,
            String description,
            BigDecimal currentStock,
            BigDecimal requiredQty,
            String unitName,
            String remarks
    ) {}

    public record ListResponse(
            UUID uuid,
            String referenceNumber,
            String title,
            String status,
            String notes,
            String createdBy,
            Instant createdAt,
            Instant updatedAt,
            List<ItemResponse> items
    ) {}
}
