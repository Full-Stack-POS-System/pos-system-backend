package com.pos.backend.dto;

import java.time.LocalDateTime;

public record ProductStockAlertEvent(
    Long shopId,
    Long productId,
    String productName,
    String sku,
    Integer stockQuantity,
    Integer threshold,
    LocalDateTime occurredAt
) {}
