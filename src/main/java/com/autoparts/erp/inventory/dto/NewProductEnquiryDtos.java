package com.autoparts.erp.inventory.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class NewProductEnquiryDtos {
    private NewProductEnquiryDtos() {}

    public record SaveItemMetadata(
            String key,
            UUID existingItemUuid,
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
            String productName,
            String brandName,
            String categoryName,
            String notes,
            boolean hasImage,
            String imageFilename,
            String imageContentType
    ) {}

    public record Response(
            UUID uuid,
            String referenceNumber,
            String title,
            String notes,
            String createdBy,
            Instant createdAt,
            Instant updatedAt,
            List<ItemResponse> items
    ) {}
}
