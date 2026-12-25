package com.autoparts.erp.inventory.dto;

import com.autoparts.erp.inventory.service.MrpBatchService.MrpBatchResponse;

import java.math.BigDecimal;

public record BatchStockOperationResponse(
        MrpBatchResponse batch,
        InventoryStockResponse productStock,
        BigDecimal quantityChange,
        BigDecimal batchQtyBefore,
        BigDecimal batchQtyAfter,
        BigDecimal productQtyBefore,
        BigDecimal productQtyAfter
) {}
