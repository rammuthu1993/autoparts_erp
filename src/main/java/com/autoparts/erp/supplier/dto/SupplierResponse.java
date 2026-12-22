package com.autoparts.erp.supplier.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record SupplierResponse(
    Long id,
    UUID uuid,
    String supplierCode,
    String supplierName,
    String supplierType,
    String contactPerson,
    String phone,
    String alternatePhone,
    String email,
    String address,
    String city,
    String state,
    String pincode,
    String gstin,
    String gstRegistrationType,
    Integer paymentTermsDays,
    BigDecimal creditLimit,
    BigDecimal outstandingBalance,
    boolean active,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    Integer leadTimeDays
) {}
