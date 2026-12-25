package com.autoparts.erp.inventory.dto;

import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchResponse;

import java.math.BigDecimal;
import java.util.List;

public record ProductMrpBatchesResponse(
        InventoryStockResponse productStock,
        List<MrpBatchResponse> batches,
        BigDecimal totalBatchRemainingQty
) {}
