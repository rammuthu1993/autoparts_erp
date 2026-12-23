package com.autoparts.erp.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class NewProductEnquiryDtos {
    private NewProductEnquiryDtos() {}

    public record SaveItemMetadata(
            String key,
            UUID existingItemUuid,
            String partNo,
            String productName,
            String brandName,
            String categoryName,
            String notes,
            boolean clearImage
    ) {}

    public record SaveEnquiryMetadata(
            String title,
            String notes,
            UUID editingUuid,
            List<SaveItemMetadata> items
    ) {}

    public record ItemResponse(
            UUID uuid,
            String partNo,
            String productName,
            String brandName,
            String categoryName,
            String notes,
            boolean hasImage,
            String imageFilename,
            String imageContentType
    ) {}

    public record UpdateStatusRequest(
            @NotBlank @Size(max = 30) String status
    ) {}

    public record Response(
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
