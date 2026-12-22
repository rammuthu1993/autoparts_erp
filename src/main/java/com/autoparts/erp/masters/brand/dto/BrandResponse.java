package com.autoparts.erp.masters.brand.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record BrandResponse(
        Long id,
        UUID uuid,
        String code,
        String name,
        String description,
        String countryOfOrigin,
        String website,
        long productCount,
        long activeProductCount,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {}
